# 音源账号接入

## 网易云音乐

`:source-netease` 是独立编译的预装音源。打开音库即可浏览公开歌单和搜索歌曲。左上角可切换到网易云音乐或本地音乐。「管理音源」可以停用、移除，在「＋ → 插件市场」重新安装。移除会清除该音源的本机网页会话和同步列表，并记住移除选择，APK 内的模块代码仍保留。

在音库「媒体库」点「登录并同步歌单」打开官网，完成验证后点「同步歌单」。在媒体库点账号可再次同步。登录页使用独立进程的 WebView，凭据由官网会话管理。主程序将昵称和歌单目录（名称、编号、数量、封面），保存在应用私有且不参与系统备份的目录。退出清除本应用的该会话及目录，保留本地收藏和历史。登录状态过期时可能仍能看到上次同步的目录。

推荐和搜索使用公开目录。点进歌单、点播和重试时，独立音源在原官网登录会话内请求曲目或短期播放地址。主程序不读取 Cookie，不持久化播放地址。曲目能否播放由网易云按账号权限决定，未授权或仅可试听时会提示。自定义音源支持文件与链接形式的 JSON 接口描述。插件市场目前只提供网易云模块，不执行第三方脚本或 MeiloX 的 .meisource 包。

## 自定义音源

自定义音源仍然只需要 search、playlists、playUrl 和 lyrics。只在音源服务明确提供授权时配置下列可选字段。在「媒体库 → 管理音源」登录，也可在「设置 → 音源管理」中管理账号。账号登录与选择音源相互独立，一次保留一个授权。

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
