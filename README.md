# zhxMcpProjects
大模型实现mcp 服务注册与发现call mcp service tools

## Spring AI 工单服务与两个 MCP 客户端

从报销系统 SSO-401 排障记录开始，在 IT 服务台准备草稿、人工确认，再用企业办公助手跨应用查单。工程只使用示例数据，默认绑定 127.0.0.1。请勿输入真实敏感资料或对外开放端口。

### 本地访问

- IT 服务台支持查询工单、准备草稿和确认提交。[http://127.0.0.1:8091/](http://127.0.0.1:8091/)
- 企业办公助手提供只读查询。[http://127.0.0.1:8092/](http://127.0.0.1:8092/)

两个应用分别登录。演示账号为 `alice` / `demo-alice` 或 `bob` / `demo-bob`。

### 运行截图

#### IT 服务台

![IT 服务台查询工单 IT-1001，右侧显示三个 MCP 工具和本次调用结果](docs/screenshots/itdesk-mcp-client.png)

#### 企业办公助手

![企业办公助手查询工单 IT-1001，右侧显示两个只读 MCP 工具和本次调用结果](docs/screenshots/office-mcp-client.png)

### 从 IntelliJ IDEA 启动

用 JDK 25 导入项目根目录的 pom.xml，等 Maven 同步完成。先运行 TicketServer（8090），再运行 ItdeskApplication（8091）。打开 [中文 MCP 调试台](http://127.0.0.1:8091/inspector.html)，用 alice / demo-alice 登录即可。调试台随服务台启动，不需要 Node.js、单独的调试进程或模型密钥。

要验证跨应用查单，再运行 OfficeApplication（8092）。client-common 是共享模块，无须启动。

### 可选的命令行启动方式

使用 JDK 25。Maven Wrapper 首次运行需要联网。工程采用 Spring Boot 4.2.1、Spring AI 2.1.1 和 H2 内存库。不需要 Docker、Python、前端构建工具或外部数据库。

在仓库根目录执行以下命令。macOS / Linux 可在一个终端启动。

```bash
java -version
bash start.sh
```

等终端打印两个页面地址后再访问。保持终端运行，Ctrl+C 停止。脚本先执行测试、打包，再把三个 JAR 复制到 .run 启动。日志分别写入 .run 下的同名 log 文件。若端口已占用，请先关闭之前启动的示例。停止服务端会清空内存工单与草稿。

也可手动执行以下步骤。Windows 使用 mvnw.cmd package，macOS / Linux 使用 ./mvnw package。打包完毕后，在工程根目录打开三个终端，各运行一条 java 命令。先启动工单服务，再启动两个助手。重新打包前先停止直接从 target 运行的应用。

```bash
java -jar ticket-mcp-server/target/ticket-mcp-server.jar
java -jar itdesk-mcp-client/target/itdesk-mcp-client.jar
java -jar office-mcp-client/target/office-mcp-client.jar
```

工单服务 http://127.0.0.1:8090/mcp 提供 MCP 协议端点。两个客户端各自使用独立的会话 Cookie。

### 在页面上验证

1. 用 alice 登录服务台。右侧应显示 ticket-service 已连接，展开工具可查看参数。点击「查 IT-1001」，再点「发送」，核对网络组、处理中。查 IT-1002 时无法看到 Bob 的工单。
2. 点击「SSO 建单」再发送。预填内容为「报销系统，2026-12-29 09:30，重新登录后仍报 SSO-401。帮我提交工单。」核对 prepare_ticket 的三个字段和 draftId。切到「我的工单」仍只有 IT-1001，再回「工单对话」。
3. 点击「确认提交」，首次生成 IT-1003，统一认证组，待受理。服务端按同一 draftId 幂等。同样的问题重新生成草稿会得到不同 ID。
4. 右上打开办公助手，用 alice 登录。只应有两个查询工具。发送「追踪 SSO 工单」，对照 list_my_tickets 的数组和回答。也可直接输入 IT-1003。若找不到旧单，请按编号查询，列表最多五张。
5. 退出后换 bob 登录，看不到 IT-1003，可查 IT-1002。点击「新对话」清除当前助手上一轮输入，工单仍在服务端。
6. 在根目录执行 ./mvnw test，验证 H2 写入、同一草稿并发确认、跨员工隔离、匿名请求、只读授权以及 MCP 工具与资源发现。

### 使用真实 DeepSeek

直连 MCP 是默认模式。它按照几个固定问法选择工具，真实调用 8090。建单仅支持预填的 SSO 案例，不能自由理解语义。页面「我的工单」始终通过 Java 直接查单。

若要让模型自动选工具，先停止旧进程，在同一个 Bash 或 zsh 终端运行下列命令，输入自己的 API Key。若分别启动两个客户端，请在各自终端设置环境变量。不要将密钥写入工程或提交到版本库。

```bash
read -rs DEEPSEEK_API_KEY
export DEEPSEEK_API_KEY
export USE_DEEPSEEK=true
bash start.sh
```

页面顶部显示 DeepSeek 才是模型模式。默认调用 https://api.deepseek.com 的 deepseek-flash，需账户有可用额度。模型会收到当前问题、上一轮用户输入、工具定义及执行结果，请只用脱敏信息。服务端本身不调用模型。可用 Ctrl+C 停止，然后执行 unset USE_DEEPSEEK DEEPSEEK_API_KEY 并重新启动恢复直连模式。模型模式可先说「报销系统重新登录仍报 SSO-401，帮我建单」，追问时补充「发生在 2026-12-29 09:30，请准备草稿」。本例仅保留上一轮用户输入，更长对话应引入会话记忆。

### 内置中文 MCP 调试台

在 IT 服务台顶部点击「MCP 调试」，或访问 http://127.0.0.1:8091/inspector.html 。登录后页面会用当前员工身份连接 ticket-service。连接失败时请先检查 8090，再点「刷新连接」。

1. 选择「工具 → 按编号查询工单」，填入 IT-1001，点「执行工具」。Alice 应看到网络组、处理中。换成 IT-1002 会显示无权查看的提示。展开「查看参数定义」核对必填项，点「原始响应」查看 MCP 返回的结果对象。
2. 「最近五张工单」不需要参数。「准备工单草稿」会写入新的草稿，但不会产生正式工单号。正式提交仍需回服务台生成并确认草稿。
3. 选择「资源 → SSO 提单指南」，点「读取资源」。再到「提示词 → 整理报障信息」，输入 SSO-401，点「获取提示词」。这些操作不请求大模型。
4. 调试页只在 itdesk-mcp-client 模块提供。InspectorController 通过同一登录会话、CSRF 校验和工具白名单转发操作。浏览器只能访问项目定义的工具、资源和模板，不能指定任意服务地址。

### 代码导览

- ticket-mcp-server 的 TicketServer 配置 HTTP Basic、应用角色和传输上下文。TicketTools 注册三个工具、一份指南和一个模板。TicketStore 用 H2 事务行锁和唯一键保证同一草稿只建一次。Confirmation 只提供 HTTP 确认接口。
- client-common 的 TicketConnection 按已登录员工创建临时同步连接并初始化。DeskController 分开处理直连、DeepSeek、查询列表和确认请求。static 为两个 Host 共享的网页资源，随各自 JAR 启动。
- itdesk-mcp-client 和 office-mcp-client 提供两个独立启动类与应用配置。为避免自动注入全局凭证，shared.yml 禁用共享 MCP 客户端自动配置，改为每次请求显式创建和关闭连接。
- 本机示例将应用和员工映射为固定教学账号，如 desk-alice，密码 local-desk-alice。固定凭证可被推算，无法提供生产身份保证。生产应使用 TLS、受众受限的短期委托令牌和服务端授权，限制 Origin、连接、调用频率与日志内容。确认页面不能代替独立审批或签名。查询列表与草稿内容也应按实际业务脱敏。

### 常见问题

- 拒绝连接时检查 IDEA 的 Run 窗口和端口。使用脚本时查看 .run 日志。客户端可先启动，等工单服务就绪后点页面「刷新」。
- 服务端重启后草稿、工单和编号恢复初始状态，旧页面需重新生成草稿。分开启动时请确保两个客户端的 TICKET_URL 指向同一个可信服务端（默认 http://127.0.0.1:8090）。
- 工具列表正常而模型失败时，检查 USE_DEEPSEEK、密钥、可用额度和网络。切回直连可单独验证工单服务。未获确认结果时请先查单，再用同一草稿重试。
