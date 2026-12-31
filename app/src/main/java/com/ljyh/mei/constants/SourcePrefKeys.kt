package com.ljyh.mei.constants

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

val UserIdKey = stringPreferencesKey("userId")
val UserNicknameKey = stringPreferencesKey("userNickname")
val UserAvatarUrlKey = stringPreferencesKey("userAvatarUrl")
val UserPhotoKey = stringPreferencesKey("userPhoto")
val CookieKey = stringPreferencesKey("cookie")
val NeteaseCsrfKey = stringPreferencesKey("neteaseCsrf")
val NeteaseMusicAKey = stringPreferencesKey("neteaseMusicA")
val NeteaseRefreshTokenKey = stringPreferencesKey("neteaseRefreshToken")
val NeteaseUrsAppIdKey = stringPreferencesKey("neteaseUrsAppId")
val NeteaseSessionTypeKey = stringPreferencesKey("neteaseSessionType")
val NeteaseWebSessionNoticeDismissedKey = booleanPreferencesKey("neteaseWebSessionNoticeDismissed")
val DeviceIdKey = stringPreferencesKey("deviceId")
val SDeviceIdKey = stringPreferencesKey("sDeviceId")
val NeteaseSecurityIdentityKey = stringPreferencesKey("neteaseSecurityIdentity")
val NeteaseLocalDeviceIdKey = stringPreferencesKey("neteaseLocalDeviceId")
val NeteaseDeviceRegisteredModelKey = stringPreferencesKey("neteaseDeviceRegisteredModel")
val NeteaseNmcidKey = stringPreferencesKey("neteaseNmcid")
val NeteaseNmdiKey = stringPreferencesKey("neteaseNmdi")
val NeteaseNmdiFinalKey = booleanPreferencesKey("neteaseNmdiFinal")
val NeteaseNmtidKey = stringPreferencesKey("neteaseNmtid")

enum class MusicQuality(val text: String, val explanation: String) {
    STANDARD("standard", "标准"),
    EXHIGH("exhigh", "极高"),
    LOSSLESS("lossless", "无损"),
    HIRES("hires", "Hi-Res"),
    JYEFFECT("jyeffect", "高清环绕声"),
    SKY("sky", "沉浸环绕声"),
    JYMASTER("jymaster", "超清母带"),
    DOLBY("dolby", "杜比全景声"),
}
