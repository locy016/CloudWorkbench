# 云端工作台网关

`cloud-workbench.service` 在 `127.0.0.1:8766` 提供工作台 API。Android 使用只授予固定业务端口访问权的 SSH 密钥和短期令牌。

发布、重启和 SSH 运维由管理员使用独立授权入口。`workspace-write` 是日常 Codex 模式。共享可写目录由 `codex-writable-roots.json` 管理。

## 本地测试与 CI

进入本目录，使用 Node.js 22.13 或更高版本运行：

```text
npm ci --ignore-scripts
npm test
```

[GitHub Actions](https://github.com/locy016/CloudWorkbench/actions/workflows/cloud-workbench-ci.yml) 使用同一套测试。生产部署后单独验证 SSH 鉴权、会话恢复、图片附件和 APK 分段更新。

## 任务页构建

`GET /v1/builds` 通过 SSH 鉴权读取本仓库的公开 CI 状态。配置专用令牌后，任务页可从 `/v1/builds/sources` 读取分支与最近提交，通过 `POST /v1/builds` 启动构建，并通过 `/v1/builds/requests/<编号>` 查看同一次运行的状态和作业日志入口。

为 `locy016/CloudWorkbench` 创建细粒度令牌，授予 `Actions: Read and write`。部署服务账号独有的 `DATA_DIR/github-actions.token` 文件，权限设为 `0600`。文件更新在下一次请求生效。APP 和公开仓库均无需配置令牌。

网关验证提交属于所选分支，将实际源码 SHA 和唯一请求编号写入 SQLite，再调用 GitHub。工作流定义取自 `main`，实际构建执行已锁定的源码。回执丢失时，网关按请求编号核对运行记录。收到同一编号时返回已保存请求。

## 数据与发布

- 程序目录为 `~/.local/lib/cloud-workbench`。业务数据位于 `~/.local/share/cloud-workbench`，其中 `workbench.db` 保存会话。生产更新源由[独立签名服务](ops/release-service/README.md)写入，网关通过 `APP_UPDATES_DIR` 读取。
- 在服务器项目副本运行 `bash android/server/ops/deploy-gateway.sh --check <提交SHA>` 验证 GitHub `main` 的当前提交。获授权后通过 `--deploy` 部署网关源码和依赖，并由既有运维入口在空闲时重启。部署数据库迁移前先做一致性备份。需要回退时把修正或回退提交合入 `main` 并重新部署。
- 工作台域名的 HTTP 和 TLS 拒绝配置见 [Nginx 切换脚本](ops/close-workbench-web-ingress.sh)。生产工作区由数据目录的 `projects.json` 配置。`cloud-workbench` 指向 `/home/xux/projects/cloud-workbench`，用于开发和验证工作台本身。源码、云端构建与正式发布流程见[项目开发说明](../../AGENTS.md)。
- 手机密钥的绑定规则见 [SSH 业务连接](ops/ssh-mobile.md)。

退役清理通过 Nginx 配置、运行状态和旧规则检查验收。证书续期单独管理。关闭工作台域名的公网解析时，现有 HTTP-01 续期无法完成。如继续使用公开受信证书，采用 DNS-01 验证。

## 工作区与会话模型

在 `projects.json` 的数组中登记 ID 为 `cloud-assistant` 的「云端助理」及其独立绝对路径。网关将此工作区设为新会话默认，并通过项目目录接口告知 APP。配置首项仍作为历史旧会话缺少工作区字段时的归属。

模型列表从服务器 Codex 的 `model/list` 读取，过滤隐藏项。网关验证选择并写入会话记录，下轮通过 `turn/start` 使用该模型。恢复同一 Codex 会话时继续应用该选择。已有工作区停用或会话正在执行时禁止切换。

## 国际资讯来源

服务端读取 `DATA_DIR/resource-sources.json`，文件存在时以整份目录为准。每条定义采用 RSS 或 Atom，填写资讯栏目、来源说明和固定 HTTPS 地址。需要固定查询参数时使用 `query`，用 `cacheSeconds` 控制刷新间隔。将完整配置写入同目录临时文件并原子替换后，下一次资讯请求会读取新定义。[内置资讯来源](src/resource-sources.json)

SSH 资讯接口支持组合传入 `category`、`q`、`source`、`from` 和 `to`。日期为 `YYYY-MM-DD`，按 UTC 比较并包含边界，可只填一端。设置日期时，仅比较来源明确提供的发布时间。网关先筛选，再按条目时间排序。去重比较原文地址（忽略跟踪参数）或 48 小时内相同的长标题，保留展示记录的原始链接。单个来源失败时仍返回其余来源，并标明暂不可用的来源。资讯最多返回 120 条。

资讯源取数或解析失败后短暂退避。聚合接口可使用进程内 6 小时内成功解析的同源结果，并返回使用缓存的来源和采集时间。网关按公开 IPv4 地址连接，并限制取数时长和响应大小。

正文接口仅接受资讯列表返回的文章标识，经 SSH 验证后从相应来源配置中的固定 HTTPS 域名获取正文。重定向使用相同的来源域名限制。网关返回纯文本段落、标题和列表，以及来源页面声明的语言。正文上限为 500 块及 80,000 字符，截断会明确标记。正文短期缓存在网关进程内。APP 将可见英文正文分成短段，复用同一私有翻译接口和缓存。

英文资讯条目从目录的 `language: "en"` 获取语言标记。翻译接口仅接受 SSH 授权请求。自动翻译请求可包含最多三条标题和摘要，旧版单条翻译仍走原接口。两种请求共用服务器缓存，命中缓存的条目无需再次推理。每次只运行一个翻译进程。部署时用 Python 3.12 虚拟环境安装 `ctranslate2==4.6.0` 和 `sentencepiece==0.2.1`。`NEWS_TRANSLATION_DIR` 指向该虚拟环境，默认路径为 `/home/xux/.local/lib/cloud-workbench-translation`。从 Argos 官方分发目录获取 `en_zh 1.9`、`en_ja 1.1`、`en_ko 1.1`、`en_fr 1.9`、`en_de 1.3` 和 `en_es 1.0`，核对包内 `metadata.json` 的语言和版本。将每个包的 `sentencepiece.model` 和 `model/` 放入虚拟环境的 `models/<目标语言>/`。[Argos 官方模型目录](https://data.argosopentech.com/argospm/v1/)

## 实验 · 智能搜索平台

已配对设备通过 SSH 请求 `GET /v1/server-data/experiments/search?q=事件关键词`。网关并行查询媒体订阅、Google 新闻和 Bing 新闻。百度和 Brave 适配器分别从服务环境读取 `WORKBENCH_BAIDU_SEARCH_KEY` 和 `WORKBENCH_BRAVE_SEARCH_KEY`，配置后才向对应服务发送搜索词。密钥只在网关端使用。[百度搜索接口](https://cloud.baidu.com/doc/qianfan-api/s/wmwbk70bv) · [Brave 新闻接口](https://api-dashboard.search.brave.com/api-reference/news/news_search/get)

响应为 NDJSON，每行是完整的 v1 页面快照。`revision` 随已完成的检索入口数增加，`complete` 标识末帧。相同关键词在两分钟内复用检索，重新连接可取得当前快照。网关用标题、摘要、共同事件词及报道日期筛选同一事件的候选，用原文地址、媒体和标题合并重复收录。媒体订阅提供的原文优先。

`articles` 中的稳定标识绑定发布者、原始标题、摘录、时间类型、阅读地址和发现渠道。`views` 决定页面呈现的视图与顺序。时间线和来源对照使用 `groups[].items` 引用报道，摘录使用 `evidence[].ref` 和 `field` 引用原始字段。客户端通过已知原生组件渲染。无匹配、单一来源、请求失败及未配置的引擎分别呈现。

Android 0.4.86 默认通过同一路径传入 `mode=explore`。v2 首帧包含完整页面，随后各帧携带 `baseRevision`、`revision` 和变更的区块、资料及证据。移动端校验基线，先合并增量，再显示最新页面。断线重连从新快照继续。

搜索先按问题拆出对象和任务，同步开始基础检索。独立的临时 Codex 规划会话只接收用户问题，可补充子查询和选择受控区块顺序。模型超时或繁忙时继续使用规则规划。文档、媒体材料和网页文本以数据传递给原生组件，每条摘录指向一条资料和原文片段。比较维度无法绑定证据时显示空值。通用网页使用 Bing，文档和旅行资料按需查询维基百科或维基导游，论文元数据使用 Crossref，影像检索使用 Wikimedia Commons。用户可在当前证据集内切换日期、固定资料和核对清单，追问时才发起新搜索。

### 0.4.87 设计补充与验收口径

| 层级 | 本版决定 | 可观察的验收结果 |
| --- | --- | --- |
| 意图与规划 | 首帧用本地规则确定骨架，模型补充对象、子查询和组件顺序，子查询分别路由至网页、新闻或论文入口。比较软件包时可读 PyPI 结构化元数据。 | 同一台平板输入技术比较、行程或新闻事件，得到不同的页面结构；检索详情区列出实际查询和入口状态。 |
| 检索与证据 | 资料按规范化 URL 及发布者标题合并，保留发现渠道。自动读取配置内的媒体正文前检查 robots 规则、主机范围及抓取间隔。外部网页文本只作为不可信资料。 | 摘录指向 `source_id`，可查看标题、域名、原文片段及原网页。多引擎收录同一篇文章只产生一条资料。 |
| 合成与编排 | 首批资料先生成摘录。后续模型根据证据生成入门与专业结论、与本题相关的比较维度。服务端验证引用编号、逐字片段、数值与对象绑定；另一次模型调用逐句核对结论。未通过的结论被舍弃。 | 比较页的结论可以有多个出处，每个有数据的单元格均能回溯。不同口径的数字可并列核对。资料不足的单元格显示“资料未说明”。 |
| 交互与保存 | 图表的统计量来自本页有发布日期的资料。点选日期能查看参与统计的证据。支持固定对比、切换解读深度、调整维度、按时间筛选、导出 Markdown 或 PDF。追问携带父页面标识，在已有资料上补充检索，标识过期时可用已有主题恢复。 | 调整视角或维度无需重新访问搜索引擎。导出包含引文与原文地址。从内置浏览器返回后保留当前页面。 |

v2 使用增量 JSONL；首帧、首条含证据帧、可核验综合结论和完成帧是不同的延迟指标。性能验收应分别记录冷查询与缓存命中的这四个时刻，并标明测量位置。进程内缓存可复用同查询和“什么是 X / X 是什么”等确定等价的问法。复杂改写需要重新检索。

可选的 Tavily 和 Serper 网页适配器分别读取 `WORKBENCH_TAVILY_KEY` 和 `WORKBENCH_SERPER_KEY`。账户授权和可用性以网关实际运行状态为准。商业化指标、跨设备持久化知识索引和托管分享链接属于后续阶段。私有配对部署使用系统文件选择器在用户指定位置保存结果。

## 实时汇率

`GET /v1/server-data/exchange-rates` 需要移动端 SSH 授权。网关读取固定的 Coinbase USD 报价源，返回支持的法币及服务器取得时间。正常请求复用 30 秒内的结果，`?refresh=1` 可请求提前更新，同一进程每 5 秒最多尝试一次。上游失败时标记已取得的缓存，首次取数失败时返回 503。[Coinbase 汇率接口](https://docs.cdp.coinbase.com/coinbase-app/track-apis/exchange-rates)
