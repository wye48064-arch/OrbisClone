# 音源账号接入

现有音源仍然只需要 search、playlists、playUrl 和 lyrics。只在音源服务明确提供授权时配置下列可选字段。音库左上选择音源后可登录，也可在「设置 → 音源管理」中管理账号。账号登录与选择音源相互独立，一次保留一个授权。

## 浏览器授权

音源 JSON 顶层的 oauth 对象需要 clientId、authorize 和 token。音源运营方需注册公开客户端和回调地址 `com.wye.orbis.music:/oauth2redirect`，支持授权码和 PKCE。授权和令牌地址必须是与 baseUrl 同源的完整 HTTPS URL。应用不接收客户端密钥。

## 扫码授权

音源的 endpoints 可增加以下三个字段。它们均为同源 HTTPS 地址，支持相对路径。接口使用 POST 表单和 JSON 响应，禁止重定向。

| 字段 | 请求表单 | 成功响应 |
| --- | --- | --- |
| startQrLogin | 空 | ticket 及同源 HTTPS 的授权页绝对地址 url |
| pollQrLogin | ticket | state 和布尔值 authenticated |
| cancelQrLogin | ticket | 任意 2xx |

等待时 state 为 pending，扫码后为 scanned，失效为 expired，三者的 authenticated 均为 false。确认后需要 state 为 authenticated、authenticated 为 true、token_type 为 Bearer、非空的 access_token，另可提供 expires_in（秒）和 displayName。请由音源服务在用户确认后签发短期且权限受限的访问令牌。二维码中只放授权页 URL。

应用每 2.2 秒轮询一次，最多两分钟。关闭未完成的登录时会尽力通知服务取消。登录成功后仅对该音源同源 HTTPS 接口附加授权。退出、过期、收到 401、移除或禁用音源时清除本地会话。退出不会注销浏览器里的第三方账号。

本项目独立实现上述适配，不运行第三方脚本，不导入 Cookie。MeiloX 的脚本插件不能直接作为 Orbis JSON 音源导入。可使用支持这些公开接口的授权服务。二维码由 ZXing Core 3.5.3 在本地生成，许可附于 app/src/main/assets/ZXing-LICENSE.txt。
