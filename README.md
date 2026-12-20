<div align="center">

# BF1 Admin Tool

**战地 1（Battlefield 1）Android 服务器管理工具**

随时随地在手机上管理你的战地 1 私服：人员名单、服务器配置、快速切图与卡行动，一站式完成。

[![Release](https://img.shields.io/github/v/release/acdc-awa/BF1AdminTool?style=flat-square&color=1B60A5&label=最新版本)](https://github.com/acdc-awa/BF1AdminTool/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/acdc-awa/BF1AdminTool/releases/latest)

</div>

---

## 核心功能

- **多账号与服务器快速切换**
  - 支持绑定多个 EA 账号与旗下服务器，顶栏合并胶囊一键下拉切换账号与目标服务器。
  - 登录凭证采用本地加密存储，并支持后台定时自动续期，减少重复登录。
- **名单管理（管理员 / VIP / 封禁）**
  - 同一页面三段式切换浏览与搜索 **管理员**、**VIP** 和 **封禁名单**，支持一键复制玩家 PID。
  - 支持通过 **玩家名（EA ID）** 或 **`#PID`** 添加与移除成员。
  - 内置服务器拥有者校验：非服主账号仍可浏览、搜索与复制管理员信息，自动拦截误操作。
- **服务器配置**
  - 支持修改服务器名称、简介（内置简繁转换与字节计数校验）、地图轮换（32 张地图与合法模式级联选择、排序与增删）以及服务器密码。
  - 完整覆盖兵种、载具、武器类别、21 项杂项规则与 5 组比例档位；折叠栏仅展示偏离官方默认的差异项，存在修改时自动提示服务器将变为「自订」，支持一键「恢复默认」。
  - 针对行动模式服务器更新内置后台静默保活与切图生效机制，避免更新后意外掉行动。
- **快速切图**
  - 直观展示当前服务器的地图轮换列表并高亮运行中的地图，点击任意地图即可确认切图，点击当前地图可重开本局。
- **卡行动**
  - 支持一键启动后台保活任务，断线自动重连并实时记录运行日志；任务运行期间自动锁定账号与服务器切换，避免冲突。

---

## 界面预览

<table>
  <tr>
    <td align="center" width="33%">
      <img src="assets/screenshots/01-hub.png" width="240" alt="服务器管理首页" /><br />
      <b>服务器管理首页</b>
    </td>
    <td align="center" width="33%">
      <img src="assets/screenshots/02-members.png" width="240" alt="名单管理" /><br />
      <b>名单管理（管理 / VIP / 封禁）</b>
    </td>
    <td align="center" width="33%">
      <img src="assets/screenshots/03-server-config.png" width="240" alt="服务器配置" /><br />
      <b>服务器配置</b>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="assets/screenshots/04-quick-map.png" width="240" alt="快速切图" /><br />
      <b>快速切图</b>
    </td>
    <td align="center" width="33%">
      <img src="assets/screenshots/05-card-tool.png" width="240" alt="卡行动" /><br />
      <b>卡行动</b>
    </td>
    <td align="center" width="33%">
      <img src="assets/screenshots/06-settings.png" width="240" alt="设置与账号管理" /><br />
      <b>设置与账号管理</b>
    </td>
  </tr>
</table>

---

## 下载与安装

1. 前往 [GitHub Releases](https://github.com/acdc-awa/BF1AdminTool/releases/latest) 下载最新版本的 `.apk` 安装包（支持 **Android 8.0 及以上**系统）。
2. 安装并打开应用，进入「设置」页面添加 EA 账号（支持网页登录或导入凭证）。
3. 为账号绑定你所管理的服务器（输入 GameID 或通过服务器列表搜索绑定）。
4. 返回「服务器管理」首页，即可开始使用各项管理功能。

---

## 常见问题

<details>
<summary><b>为什么在「管理员」页面看不到添加/移除按钮？</b></summary>
<br />
战地 1 官方限制仅<b>服务器拥有者（服主）</b>账号才能增减管理员。使用普通管理员账号登录时，应用会自动切换为只读浏览模式（仍可正常浏览、搜索与复制 PID）；VIP 与封禁管理不受此限制。
</details>

<details>
<summary><b>修改「自定义配置」或设置密码后，为什么提示服务器类型将变为「自订」？</b></summary>
<br />
只要服务器密码非空，或兵种、载具、武器类别、杂项规则、比例档位中任意一项偏离官方默认，服务器在游戏内列表就会被归类为「自订」。如需恢复标准服，点击自定义配置栏右侧的<b>「恢复默认」</b>并更新服务器即可。
</details>

<details>
<summary><b>更新行动服配置时为什么耗时稍长？</b></summary>
<br />
无人状态下直接更新行动服会导致服务器退化为普通模式。应用会在后台静默完成占位、提交更新并切图使其生效，整个过程约需十几秒，期间保持在页面等待提示完成即可。
</details>

<details>
<summary><b>账号凭证安全吗？会不会经常掉登录？</b></summary>
<br />
所有登录凭证仅保存在你的设备本地并经过加密存储，不会上传至任何第三方服务器。应用会在后台按周期自动刷新会话，长期使用无需频繁重新登录。
</details>

---

## 反馈与声明

- 使用过程中遇到问题或有功能建议，欢迎前往 [Issues](https://github.com/acdc-awa/BF1AdminTool/issues) 提交反馈。
- **免责声明**：本项目为第三方开源工具，与 Electronic Arts（EA）或 DICE 无任何官方隶属关系。Battlefield 1 及相关商标归其各自所有者所有。请合理合规使用本工具管理个人服务器。
