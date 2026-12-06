# Nodyssey iOS 自用预览工程

基于 [5151561/nodyssey](https://github.com/5151561/nodyssey)，保留上游代码、作者和许可证。本仓库不是官方发行版。

## 当前范围

第一批只处理权限误判，不代表完整优化方案已经实现：

- 将本站等级限制、私有帖和登录提示的检测范围，与普通列表标题、帖子正文、回复、脚本等内容分开。
- 保留真正的 Lv5 等级墙、私有页、登录墙以及原 Cloudflare、限流、HTTP 判定逻辑。
- 为其它未配置站点保留原检测行为。
- 添加合成列表 fixture 和 commonTest 回归测试，不包含本机账号或抓取的私有响应。
- 添加独立的手动 iOS 构建工作流，不触发 Android 发布。

源码已修改不等于 Kotlin 测试通过。本地环境没有 Java/Kotlin/Xcode；编译、格式检查和运行测试要以 Actions 的实际结果为准。

## 构建

工作流：`.github/workflows/ios-personal-preview.yml`（Personal iOS preview）。

仅 `workflow_dispatch` 手动触发。推送本分支不会自动启动 macOS 构建，也不会自动发布 Release。私有仓库运行可能消耗 Actions 套餐额度或产生账号现有规则允许的费用；本工程不会修改账户预算或购买额度。

流程：

1. 配置 JDK 21、Android SDK、Gradle、Kotlin/Native。
2. 检查修改模块格式，运行 `:shared:jvmTest` 与 `:shared:macosArm64Test`。
3. 仅在前述步骤成功后执行 Xcode Release archive，禁用代码签名。
4. 核对 Bundle ID，打包并校验 IPA，生成 SHA-256 和源提交说明。
5. 上传到该 Actions 运行的 artifacts，保留七天。失败时保留三天诊断报告。

产物为**未签名 IPA**。需要 LC 或用户自己的合法签名安装流程；本仓库不包含 Apple 账户、P12、描述文件、配对资料或登录凭证。

## 数据边界

- 不读取或提交本机 LC 应用容器、数据库、Cookie、密码及账号缓存。
- 不自动安装、不替换已安装包、不清理用户数据。
- Bundle ID 仍为 `io.github.nodyssey`，没有做数据库结构迁移。
- 尚未验证 LC 导入覆盖及原数据容器关联，不能承诺随意导入都能保留数据；不要用卸载重装作为默认更新办法。

## 后续待做

- 原生验证码：核实主/子框架导航规则，补失败、超时、重试；验证网页登录和会话同步。
- 修正“v1 还是只读的”等遗留空状态文案。
- 图片加载、仅 Wi-Fi 图片策略、长帖与评论处理的性能优化。
- 阅读密度、独立行距、减少动画以及低频菜单收纳。

功能裁剪尚没有逐项确认，未直接删除现有功能。按自用需求不新增备份、恢复、云同步或 AI 功能。
