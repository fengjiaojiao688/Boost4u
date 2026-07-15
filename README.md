Boost4u

> 基于 AEO 驱动的 AI 内容营销与品牌效能分析平台  
> An AEO-driven AI content marketing and brand effectiveness platform

Boost4u 是一个使用 Java 21 和 Spring Boot 构建的本地 Web 应用，帮助品牌监测其在生成式 AI 中的可见度，分析品牌与竞品的内容差距，并完成内容创作、渠道推荐和多角色质量评审。

Boost4u is a local web application built with Java 21 and Spring Boot. It helps brands monitor their visibility in generative AI, analyze content gaps against competitors, create marketing content, recommend distribution channels, and review content through multiple expert roles.

## 中文说明

### 项目背景

传统 SEO 主要关注搜索结果页中的关键词排名，而生成式搜索会直接组织答案并推荐品牌。企业不仅需要知道品牌是否被提及，还需要了解品牌在什么位置出现、以何种情感被描述，以及与竞品相比存在哪些内容缺口。

Boost4u 围绕 AEO（Answer Engine Optimization，答案引擎优化）构建“监测、分析、创作、分发、评审”的业务闭环。本项目由成熟的 Python 原型迁移而来，迁移过程中保留了原有产品思想和视觉体验，并使用 Java 企业级技术重新实现后端链路。

### 核心功能

- **品牌洞察**：生成中性消费者问题，并行调用 GLM、DeepSeek、Qwen 和 Kimi，统计品牌提及率、提及位置和情感倾向。
- **搜索可见度分析**：通过 Qwen 联网搜索品牌与竞品信息，再由 DeepSeek完成结构化诊断。
- **五维内容分析**：输出主题聚类、关键词机会、竞品表达差距、整体及属性级情感分析和行动建议。
- **内容创作工作台**：依次生成创意方向、候选标题、文章大纲和分节正文，并支持导出 DOCX 和 PDF。
- **渠道智能推荐**：根据品牌、行业和已有来源推荐内容平台，给出推荐理由、受众契合度和内容适配建议。
- **多角色内容评审**：四个评审 Agent 从搜索可见性、读者体验、品牌一致性和竞争差异化角度比较两个版本，再由首席评审 Agent 综合裁决。
- **本地数据持久化**：通过 MyBatis 和 H2 保存品牌配置、工作流状态及历史分析快照。
- **显式 Demo 模式**：输入 `demo` 作为密钥即可使用稳定的演示数据，不会发起外部模型请求。

### 技术栈

| 层次 | 技术 | 主要职责 |
|---|---|---|
| 前端 | HTML、CSS、JavaScript | 页面交互、结果展示和 SSE 渐进式正文渲染 |
| Web 框架 | Spring Boot 3.3.5、Tomcat 10.1 | 静态资源、REST API 和应用生命周期 |
| 业务层 | Controller、Service | 业务流程编排、结果标准化和异常处理 |
| 数据层 | MyBatis、HikariCP、H2 | 会话配置、状态和历史记录持久化 |
| AI 网关 | Java `HttpClient`、Jackson | OpenAI 兼容接口调用和 JSON 解析 |
| 文档导出 | Apache POI、OpenPDF | DOCX 和 PDF 生成 |

### 模型分工

项目通过一个 DashScope API Key 访问 OpenAI 兼容接口，模型配置位于 `src/main/resources/application.properties`。

| 用途 | 默认模型 |
|---|---|
| 主分析、内容生成、渠道推荐和评审 | `deepseek-v3.2` |
| 联网搜索与语料采集 | `qwen-plus` |
| 品牌提及追踪 | `glm-5.1`、`deepseek-v3.2`、`qwen-plus`、`kimi-k2.5` |

模型返回的结构化内容会经过 JSON 提取、尾随逗号清理和一次自动修复。连续解析失败时，系统会返回明确错误，不会静默替换成演示数据。

### 运行要求

- JDK 21
- Maven 3.9 或更高版本
- Chrome、Edge 或其他现代浏览器
- Demo 模式无需外部 AI 服务
- 真实模式需要有效的阿里云百炼 DashScope API Key 和网络连接

### 快速启动

克隆仓库并进入项目目录：

```bash
git clone <your-repository-url>
cd boost4u-java
```

使用 Maven 启动：

```bash
mvn spring-boot:run
```

或者先构建再运行 JAR：

```bash
mvn clean package
java -jar target/boost4u-1.1.0.jar
```

启动成功后访问：

```text
http://localhost:8080/
```

首次进入配置页时：

1. 输入 `demo` 可进入离线演示模式。
2. 输入有效的 DashScope API Key 可启用真实模型调用。
3. 填写品牌、行业、竞品和品牌画像。
4. 点击“保存并进入工作台”。

### 在 Eclipse 中打开

1. 选择 `File > Import`。
2. 选择 `Maven > Existing Maven Projects`。
3. 将仓库根目录设置为 `Root Directory`。
4. 选中检测到的 `pom.xml` 并完成导入。
5. 确认项目 JRE 为 Java 21。
6. 运行 `Boost4uApplication.java`，并在浏览器访问 `http://localhost:8080/`。

### 项目结构

```text
boost4u-java/
|-- src/main/java/cn/edu/uibe/boost4u/
|   |-- config/          # 静态资源等 Web 配置
|   |-- controller/      # REST API 与统一异常处理
|   |-- mapper/          # MyBatis 数据访问接口
|   |-- model/           # 会话和历史记录实体
|   `-- service/         # AI 网关、业务流程、会话和导出服务
|-- src/main/resources/
|   |-- static/          # HTML、CSS、JavaScript 和图片
|   |-- application.properties
|   `-- schema.sql
|-- src/test/            # AI 网关单元测试
|-- pom.xml
`-- README.md
```

### 主要业务流程

```text
品牌配置
  -> 平衡查询生成
  -> 多模型品牌可见度监测
  -> 内容洞察与竞品差距分析
  -> 内容方向、标题、大纲和正文生成
  -> 渠道推荐与多角色质量评审
  -> H2 状态及历史快照保存
```

### 测试

运行单元测试：

```bash
mvn test
```

当前测试主要覆盖模型路由、显式 Demo 模式、服务商错误透传、Markdown JSON 提取以及格式错误 JSON 的自动修复。

### 数据与安全说明

- 数据默认写入运行目录下的 `data/boost4u.mv.db`。
- 当前课程版本会在本地 H2 数据库中保存 API Key，读取配置时只向前端返回脱敏值。
- 请勿将 `data/`、真实 API Key、运行日志或客户数据提交到 GitHub。
- 当前版本没有正式的用户认证、角色权限、HTTPS、限流和审计功能，仅适合本地演示或原型验证。
- 如需部署到内网或公网，应增加身份认证、密钥托管、权限控制、HTTPS、日志脱敏和内容安全审核。

### 已知限制

- 第三方模型的可用性、时延和输出质量受服务商及网络环境影响。
- H2 文件数据库适合本地单机使用，不适合高并发生产环境。
- SSE 用于在浏览器中渐进展示正文，但上游模型请求目前仍为非流式调用。
- 情感比例和关键词频次属于模型基于当前语料生成的相对诊断指标，不等同于全量市场统计。
- 渠道推荐和多角色评审属于决策辅助，正式发布和预算投入仍需人工确认。

---

## English

### Background

Traditional SEO mainly focuses on keyword rankings in search result pages. Generative search, however, synthesizes direct answers and recommends brands inside those answers. Organizations therefore need to know not only whether a brand is mentioned, but also where it appears, how it is described, and how its content positioning compares with competitors.

Boost4u builds an AEO (Answer Engine Optimization) workflow around monitoring, analysis, creation, distribution, and review. The project was migrated from a mature Python prototype. Instead of translating functions line by line, the migration preserves the original product concept and visual experience while rebuilding the backend with Java enterprise technologies.

### Key Features

- **Brand intelligence:** Generates neutral consumer questions and queries GLM, DeepSeek, Qwen, and Kimi concurrently to measure mention rate, mention position, and sentiment.
- **Search visibility analysis:** Uses Qwen for web-enabled brand and competitor research, followed by structured analysis with DeepSeek.
- **Five-stage content intelligence:** Produces topic clusters, keyword opportunities, competitive expression gaps, overall and attribute-level sentiment, and actionable recommendations.
- **Content studio:** Generates creative directions, candidate titles, outlines, and section-level article content, with DOCX and PDF export.
- **Channel recommendations:** Recommends content platforms based on the brand, market niche, and existing source clues, including rationale, audience fit, and adaptation advice.
- **Multi-role content review:** Four review agents compare two versions from search visibility, reader experience, brand consistency, and competitive differentiation perspectives. A chief review agent then produces the final decision.
- **Local persistence:** Stores brand configuration, workflow state, and historical analysis snapshots with MyBatis and H2.
- **Explicit Demo mode:** Enter `demo` as the API key to use deterministic demonstration data without calling external models.

### Technology Stack

| Layer | Technology | Responsibility |
|---|---|---|
| Frontend | HTML, CSS, JavaScript | User interaction, result rendering, and progressive SSE display |
| Web framework | Spring Boot 3.3.5, Tomcat 10.1 | Static resources, REST APIs, and application lifecycle |
| Business layer | Controller, Service | Workflow orchestration, output normalization, and error handling |
| Data layer | MyBatis, HikariCP, H2 | Session configuration, state, and history persistence |
| AI gateway | Java `HttpClient`, Jackson | OpenAI-compatible API calls and JSON processing |
| Document export | Apache POI, OpenPDF | DOCX and PDF generation |

### Model Routing

The application uses one DashScope API key with an OpenAI-compatible endpoint. Model settings are defined in `src/main/resources/application.properties`.

| Purpose | Default model |
|---|---|
| Primary analysis, generation, channel recommendation, and review | `deepseek-v3.2` |
| Web search and corpus collection | `qwen-plus` |
| Brand mention tracking | `glm-5.1`, `deepseek-v3.2`, `qwen-plus`, `kimi-k2.5` |

Structured model output passes through JSON extraction, trailing-comma cleanup, and one automatic repair attempt. If parsing fails twice, the application returns an explicit error instead of silently replacing the response with demo data.

### Requirements

- JDK 21
- Maven 3.9 or later
- Chrome, Edge, or another modern browser
- No external AI service is required for Demo mode
- Live mode requires a valid Alibaba Cloud Model Studio DashScope API key and network access

### Quick Start

Clone the repository and enter the project directory:

```bash
git clone <your-repository-url>
cd boost4u-java
```

Run with Maven:

```bash
mvn spring-boot:run
```

Alternatively, build and run the executable JAR:

```bash
mvn clean package
java -jar target/boost4u-1.1.0.jar
```

Open the application after startup:

```text
http://localhost:8080/
```

On the initial configuration page:

1. Enter `demo` to use offline demonstration mode.
2. Enter a valid DashScope API key to enable live model calls.
3. Configure the brand, niche, competitors, and brand persona.
4. Select **Save and enter workspace**.

### Opening the Project in Eclipse

1. Select `File > Import`.
2. Choose `Maven > Existing Maven Projects`.
3. Select the repository root as the `Root Directory`.
4. Select the detected `pom.xml` and finish the import.
5. Confirm that the project JRE is Java 21.
6. Run `Boost4uApplication.java` and open `http://localhost:8080/`.

### Project Structure

```text
boost4u-java/
|-- src/main/java/cn/edu/uibe/boost4u/
|   |-- config/          # Web and static-resource configuration
|   |-- controller/      # REST APIs and centralized exception handling
|   |-- mapper/          # MyBatis data-access interfaces
|   |-- model/           # Session and history entities
|   `-- service/         # AI gateway, workflows, sessions, and export services
|-- src/main/resources/
|   |-- static/          # HTML, CSS, JavaScript, and image assets
|   |-- application.properties
|   `-- schema.sql
|-- src/test/            # AI gateway unit tests
|-- pom.xml
`-- README.md
```

### Main Workflow

```text
Brand configuration
  -> Balanced query generation
  -> Multi-model brand visibility monitoring
  -> Content intelligence and competitor gap analysis
  -> Direction, title, outline, and article generation
  -> Channel recommendation and multi-role content review
  -> H2 state and history persistence
```

### Testing

Run the unit tests with:

```bash
mvn test
```

The current tests focus on model routing, explicit Demo mode, provider error propagation, JSON extraction from Markdown, and automatic repair of malformed JSON output.

### Data and Security

- Data is stored by default in `data/boost4u.mv.db` under the application working directory.
- The current course-project version stores the API key in the local H2 database. Configuration responses expose only a masked value to the browser.
- Never commit `data/`, real API keys, runtime logs, or customer data to GitHub.
- The current version does not provide production authentication, role-based authorization, HTTPS, rate limiting, or auditing. It is intended for local demonstrations and prototype validation.
- Before intranet or public deployment, add authentication, managed secret storage, access control, HTTPS, log redaction, and content-safety review.

### Known Limitations

- Third-party model availability, latency, and output quality depend on the provider and network environment.
- The H2 file database is intended for local single-machine usage, not high-concurrency production workloads.
- SSE provides progressive rendering in the browser, but the upstream model request is currently non-streaming.
- Sentiment percentages and keyword frequencies are relative model-generated diagnostic indicators, not full-market statistics.
- Channel recommendations and multi-role reviews support human decisions; final publication and budget allocation still require human approval.
