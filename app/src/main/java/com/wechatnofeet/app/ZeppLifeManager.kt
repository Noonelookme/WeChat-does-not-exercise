package com.wechatnofeet.app

import android.util.Log
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.LocalDate
import java.time.ZoneId

class ZeppLifeManager(private val settings: SettingsManager) {

    companion object {
        private const val TAG = "ZeppLifeManager"
        private const val TOKEN_URL = "https://api-user.zepp.com/registrations/%s/tokens"
        private const val LOGIN_URL = "https://account.zepp.com/v2/client/login"
        private const val APP_TOKEN_URL = "https://account-cn.zepp.com/v1/client/app_tokens"
        private const val UPLOAD_URL = "https://api-mifit-cn.zepp.com/v1/data/step_data.json"
        private const val RELAY_LOGIN_URL = "http://localhost:28888/login"
        // 从 Zepp Life App 6.15.5 获取的实际版本号
        private const val ZEPP_APP_VERSION = "6.15.5"
        private const val ZEPP_USER_AGENT = "MiFit/6.15.5 (Android; 14; Redmi K30 Ultra)"
        private const val REDIRECT_URI = "https://s3-us-west-2.amazonaws.com/hm-registration/successsignin.html"
        private const val APP_NAME = "com.xiaomi.hm.health"
        private const val APP_VERSION = "6.15.5"
        private const val CLIENT_ID = "HuaMi"
        private const val DN = "account.huami.com,api-user.huami.com,api-watch.huami.com,api-analytics.huami.com,app-analytics.huami.com,api-mifit.huami.com"
        private const val PROXY_URL = "https://www.135top.com/"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .followRedirects(false)
        .cookieJar(object : CookieJar {
            private val cookieStore = mutableListOf<Cookie>()
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                cookieStore.addAll(cookies)
            }
            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                return cookieStore.filter { it.matches(url) }
            }
        })
        .build()

    // 代理 API 专用客户端（接受 135top.com 的证书 hostname 不匹配）
    private val proxyClient = OkHttpClient.Builder()
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .hostnameVerifier { _, _ -> true }
        .cookieJar(object : CookieJar {
            private val cookieStore = mutableListOf<Cookie>()
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                cookieStore.addAll(cookies)
            }
            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                return cookieStore
            }
        })
        .build()

    private val gson = Gson()

    data class LoginResponse(
        @SerializedName("token_info") val tokenInfo: TokenInfo? = null,
        @SerializedName("user_id") val userId: String? = null,
        val message: String? = null,
        val result: String? = null
    )

    data class TokenInfo(
        @SerializedName("app_token") val appToken: String? = null,
        @SerializedName("login_token") val loginToken: String? = null,
        @SerializedName("user_id") val userId: String? = null
    )

    data class AppTokenResponse(
        @SerializedName("app_token") val appToken: String? = null,
        @SerializedName("login_token") val loginToken: String? = null,
        val message: String? = null,
        val result: String? = null
    )

    data class UploadResponse(
        val result: String? = null,
        val message: String? = null
    )

    data class StepData(
        val date: String,
        val data: List<StepEntry>
    )

    data class StepEntry(
        val steps: Int,
        val time: String
    )

    /**
     * 登录 Zepp Life 账号
     *
     * 两步流程（参考开源项目 mimotion / checkinpanel / hacking-mifit-api）：
     * 1. POST api-user.huami.com/tokens → 获取 access token（密码明文）
     * 2. POST account.huami.com/v2/client/login → 获取 login_token + 可选 app_token
     * 3. GET account-cn.huami.com/v1/client/app_tokens → 获取 app_token（第2步没拿到的话）
     */
    suspend fun login(account: String, password: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            // 代理模式：跳过 API 登录，直接保存账号密码
            if (settings.zeppLifeUseProxy) {
                settings.zeppLifeAccount = account
                settings.zeppLifePassword = password
                settings.zeppLifeLoginToken = "proxy"
                settings.zeppLifeAppToken = "proxy"
                Log.d(TAG, "Proxy mode login: account saved")
                return@withContext Result.success("登录成功（代理模式）")
            }

            // 尝试通过中继服务器登录（绕过 IP 限流）
            val relayResult = relayLogin(account, password)
            if (relayResult != null) {
                return@withContext relayResult
            }
            Log.d(TAG, "Relay login failed, trying direct login")

            val encodedAccount = java.net.URLEncoder.encode(account, "UTF-8")

            // ===== Step 1: 获取 access token =====
            val tokenFormBody = FormBody.Builder()
                .add("client_id", CLIENT_ID)
                .add("password", password)  // 明文密码（所有已知项目均明文传输）
                .add("redirect_uri", REDIRECT_URI)
                .add("token", "access")
                .add("state", "REDIRECTION")
                .build()

            val tokenRequest = Request.Builder()
                .url(String.format(TOKEN_URL, encodedAccount))
                .post(tokenFormBody)
                .header("User-Agent", "MiFit/6.15.5 (Android; 14; Redmi K30 Ultra)")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .build()

            val tokenResponse = client.newCall(tokenRequest).execute()
            val tokenCode = tokenResponse.code

            if (tokenCode == 429) {
                Log.e(TAG, "Token request rate limited (429)")
                return@withContext Result.failure(Exception("登录失败：请求过于频繁，请稍后再试"))
            }

            val location = tokenResponse.header("Location")
            if (location.isNullOrBlank()) {
                Log.e(TAG, "No location header in token response, code=$tokenCode")
                if (tokenCode == 200) {
                    val bodyPreview = tokenResponse.body?.string()?.take(200) ?: "empty"
                    Log.e(TAG, "Token response body: $bodyPreview")
                }
                return@withContext Result.failure(Exception("登录失败：服务器返回异常，请检查账号密码"))
            }

            val accessToken = extractQueryParam(location, "access")
            if (accessToken == null) {
                Log.e(TAG, "No access token in location: $location")
                return@withContext Result.failure(Exception("登录失败：无法获取 access token"))
            }

            val countryCode = extractQueryParam(location, "country_code") ?: "CN"
            Log.d(TAG, "Step 1 success: access token obtained, country=$countryCode")

            // ===== Step 2: 获取 login_token 和 app_token =====
            val loginFormBody = FormBody.Builder()
                .add("app_name", APP_NAME)
                .add("dn", DN)
                .add("device_id", settings.deviceId)
                .add("device_model", "android_phone")
                .add("app_version", APP_VERSION)
                .add("allow_registration", "false")
                .add("third_name", "huami")
                .add("grant_type", "access_token")
                .add("country_code", countryCode)
                .add("code", accessToken)
                .build()

            val loginRequest = Request.Builder()
                .url(LOGIN_URL)
                .post(loginFormBody)
                .header("User-Agent", "MiFit/6.15.5 (Android; 14; Redmi K30 Ultra)")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .build()

            val loginResponse = client.newCall(loginRequest).execute()
            val loginBody = loginResponse.body?.string() ?: ""
            Log.d(TAG, "Step 2 response: $loginBody")

            if (loginResponse.code == 429) {
                return@withContext Result.failure(Exception("登录失败：请求过于频繁，请稍后再试"))
            }

            val loginResp = try {
                gson.fromJson(loginBody, LoginResponse::class.java)
            } catch (_: Exception) { null }

            if (loginResp == null || loginResp.tokenInfo == null || loginResp.tokenInfo.loginToken.isNullOrBlank()) {
                val msg = loginResp?.message ?: loginResp?.result ?: "登录失败"
                return@withContext Result.failure(Exception(msg))
            }

            val loginToken = loginResp.tokenInfo.loginToken!!
            val userId = loginResp.tokenInfo.userId ?: loginResp.userId ?: ""

            // Step 2 可能已经返回 app_token，检查一下
            var appToken = loginResp.tokenInfo.appToken ?: ""

            // ===== Step 3: 如果需要，获取 app_token =====
            if (appToken.isBlank()) {
                val appTokenUrl = "$APP_TOKEN_URL?app_name=$APP_NAME&dn=$DN&login_token=$loginToken"
                val appTokenRequest = Request.Builder()
                    .url(appTokenUrl)
                    .get()
                    .header("User-Agent", "MiFit/6.15.5 (Android; 14; Redmi K30 Ultra)")
                    .build()

                val appTokenResponse = client.newCall(appTokenRequest).execute()
                val appTokenBody = appTokenResponse.body?.string() ?: ""
                Log.d(TAG, "Step 3 response: $appTokenBody")

                val appTokenResp = try {
                    gson.fromJson(appTokenBody, AppTokenResponse::class.java)
                } catch (_: Exception) { null }

                appToken = appTokenResp?.appToken ?: ""
            }

            if (appToken.isBlank()) {
                Log.w(TAG, "App token not obtained, upload may fail")
            }

            // 保存所有登录信息
            settings.zeppLifeAccount = account
            settings.zeppLifePassword = password
            settings.zeppLifeLoginToken = loginToken
            settings.zeppLifeUserId = userId
            settings.zeppLifeAppToken = appToken

            Log.d(TAG, "Login success: login_token=$loginToken, app_token=${if (appToken.isNotBlank()) "yes" else "no"}, userId=$userId")
            Result.success("登录成功")

        } catch (e: Exception) {
            Log.e(TAG, "Login error", e)
            Result.failure(e)
        }
    }

    private fun extractQueryParam(url: String, param: String): String? {
        return try {
            val query = url.substringAfter("?")
            query.split("&").firstOrNull { it.startsWith("$param=") }?.substringAfter("=")
        } catch (_: Exception) { null }
    }

    /**
     * 通过中继服务器登录（用于绕过 IP 限流）
     */
    private suspend fun relayLogin(account: String, password: String): Result<String>? {
        return try {
            val postBody = "account=${java.net.URLEncoder.encode(account, "UTF-8")}&password=${java.net.URLEncoder.encode(password, "UTF-8")}"
            val requestBody = postBody.toRequestBody("application/x-www-form-urlencoded".toMediaType())

            val request = Request.Builder()
                .url(RELAY_LOGIN_URL)
                .post(requestBody)
                .header("User-Agent", "MiFit/6.15.5 (Android; 14; Redmi K30 Ultra)")
                .build()

            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: ""
            Log.d(TAG, "Relay response: $body")

            val resp = try { gson.fromJson(body, RelayLoginResponse::class.java) } catch (_: Exception) { null }
            if (resp == null || resp.code != 200 || resp.data == null) {
                Log.w(TAG, "Relay returned error: ${resp?.message}")
                return null
            }

            settings.zeppLifeAccount = account
            settings.zeppLifePassword = password
            settings.zeppLifeLoginToken = resp.data.loginToken
            settings.zeppLifeUserId = resp.data.userId
            settings.zeppLifeAppToken = resp.data.appToken

            Log.d(TAG, "Relay login success")
            Result.success("登录成功")
        } catch (e: Exception) {
            Log.e(TAG, "Relay login error", e)
            null  // 中继失败，走正常流程
        }
    }

    data class RelayLoginResponse(
        val code: Int = 0,
        val message: String? = null,
        val data: RelayLoginData? = null
    )

    data class RelayLoginData(
        @SerializedName("login_token") val loginToken: String = "",
        @SerializedName("app_token") val appToken: String = "",
        @SerializedName("user_id") val userId: String = ""
    )

    /**
     * 上传步数到 Zepp Life（单条）
     */
    suspend fun uploadSteps(steps: Int): Result<String> {
        val today = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString()
        val currentTime = "$today 20:00:00"
        return uploadStepEntries(listOf(StepEntry(steps = steps, time = currentTime)))
    }

    /**
     * 上传步数到 Zepp Life（批量，用于缓增模式）
     */
    suspend fun uploadSteps(entries: List<StepEntry>): Result<String> {
        return uploadStepEntries(entries)
    }

    private suspend fun uploadStepEntries(entries: List<StepEntry>): Result<String> = withContext(Dispatchers.IO) {
        try {
            // 第三方代理模式
            if (settings.zeppLifeUseProxy) {
                return@withContext proxyUpload(entries)
            }

            val loginToken = settings.zeppLifeLoginToken
            val appToken = settings.zeppLifeAppToken

            if (loginToken.isBlank()) {
                return@withContext Result.failure(Exception("未登录，请先登录 Zepp Life 账号"))
            }

            val today = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString()

            val stepData = StepData(
                date = today,
                data = entries
            )

            val jsonBody = gson.toJson(stepData)
            Log.d(TAG, "Upload data: $jsonBody")

            val requestBody = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType())

            val request = Request.Builder()
                .url(UPLOAD_URL)
                .post(requestBody)
                .header("Authorization", "Bearer $loginToken")
                .header("apptoken", appToken)
                .header("User-Agent", "MiFit/6.15.5 (Android; 14; Redmi K30 Ultra)")
                .header("Content-Type", "application/json")
                .build()

            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: ""

            Log.d(TAG, "Upload response: $body")

            val uploadResp = gson.fromJson(body, UploadResponse::class.java)

            if (uploadResp.result == "success" || body.contains("success")) {
                val finalSteps = entries.lastOrNull()?.steps ?: 0
                Log.d(TAG, "Upload success: $finalSteps steps")
                Result.success("上传成功")
            } else {
                if (body.contains("token") || body.contains("401") || body.contains("unauthorized")) {
                    settings.zeppLifeLoginToken = ""
                    return@withContext Result.failure(Exception("登录已过期，请在 App 中重新登录"))
                }
                val msg = uploadResp.message ?: uploadResp.result ?: "上传失败"
                Result.failure(Exception(msg))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Upload error", e)
            Result.failure(e)
        }
    }

    /**
     * 第三方代理上传：通过 135top.com 代理登录，然后用获取到的 Token 直调 Zepp Life API 上传步数
     *
     * 两步流程：
     * 1. POST user+pwd 到 135top.com 登录，获取 login_token + app_token
     * 2. 用 login_token/app_token 直调 Zepp Life API（绝对设置步数，非增量累加）
     */
    private suspend fun proxyUpload(entries: List<StepEntry>): Result<String> {
        return try {
            val account = settings.zeppLifeAccount
            val password = settings.zeppLifePassword

            if (account.isBlank() || password.isBlank()) {
                return Result.failure(Exception("未设置 Zepp Life 账号密码"))
            }

            // ===== Step 1: Login to 135top.com =====
            val loginBody = "user=${java.net.URLEncoder.encode(account, "UTF-8")}&pwd=${java.net.URLEncoder.encode(password, "UTF-8")}&login-button="
            val loginRequestBody = loginBody.toRequestBody("application/x-www-form-urlencoded".toMediaType())

            val loginRequest = Request.Builder()
                .url(PROXY_URL)
                .post(loginRequestBody)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Redmi K30 Ultra) AppleWebKit/537.36")
                .header("Referer", "https://www.135top.com/")
                .build()

            val loginResponse = proxyClient.newCall(loginRequest).execute()
            val loginBodyStr = loginResponse.body?.string() ?: ""
            Log.d(TAG, "135top login response: ${loginBodyStr.take(500)}")

            if (!loginResponse.isSuccessful) {
                Log.e(TAG, "Proxy login failed: ${loginResponse.code}")
                return Result.failure(Exception("代理登录失败"))
            }

            val loginJson = try { gson.fromJson(loginBodyStr, Map::class.java) } catch (_: Exception) { null }
            val loginResult = loginJson?.get("result") as? String
            if (loginResult != "ok" || loginJson == null) {
                val msg = loginJson?.get("message") as? String ?: "代理登录失败"
                Log.e(TAG, "Proxy login error: $msg")
                return Result.failure(Exception(msg))
            }

            val tokenInfo = loginJson["token_info"] as? Map<*, *>
            val loginToken = tokenInfo?.get("login_token") as? String ?: ""
            val appToken = tokenInfo?.get("app_token") as? String ?: ""
            val userIdRaw = tokenInfo?.get("user_id")
            val userId = when (userIdRaw) {
                is Number -> userIdRaw.toLong().toString()
                else -> userIdRaw?.toString() ?: ""
            }

            if (loginToken.isBlank()) {
                Log.e(TAG, "Proxy login: missing login_token")
                return Result.failure(Exception("代理登录失败：未获取到 login_token"))
            }

            settings.zeppLifeLoginToken = loginToken
            settings.zeppLifeAppToken = appToken
            settings.zeppLifeUserId = userId

            Log.d(TAG, "Proxy login success: login_token=$loginToken, user_id=$userId")

            // ===== Step 2: 用 Zepp Life API 直接设置步数（绝对设置）=====
            val today = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString()
            val stepData = StepData(date = today, data = entries)
            val jsonBody = gson.toJson(stepData)
            Log.d(TAG, "Proxy upload data: $jsonBody")

            val requestBody = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType())

            val uploadRequest = Request.Builder()
                .url(UPLOAD_URL)
                .post(requestBody)
                .header("Authorization", "Bearer $loginToken")
                .header("apptoken", appToken)
                .header("User-Agent", "MiFit/6.15.5 (Android; 14; Redmi K30 Ultra)")
                .header("Content-Type", "application/json")
                .build()

            val uploadResponse = client.newCall(uploadRequest).execute()
            val body = uploadResponse.body?.string() ?: ""
            Log.d(TAG, "Proxy Zepp Life upload response: $body")

            val uploadResp = gson.fromJson(body, UploadResponse::class.java)

            if (uploadResp.result == "success" || body.contains("success")) {
                Result.success("上传成功")
            } else {
                val msg = uploadResp.message ?: uploadResp.result ?: "上传失败"
                Result.failure(Exception(msg))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Proxy upload error", e)
            Result.failure(e)
        }
    }

    fun logout() {
        settings.zeppLifeLoginToken = ""
        settings.zeppLifeUserId = ""
        settings.zeppLifeAppToken = ""
    }
}
