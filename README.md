# ThreadHub

一个支持 Markdown 创作、关注动态、全文搜索与文章问答的技术交流社区。

- [前端](frontend/) 使用 React、TypeScript 和 Vite，生产环境由 Nginx 提供页面和 API 代理。
- [后端](backend/) 使用 Java 21、Spring Boot、MyBatis 和 Spring Security。
- MySQL 保存业务数据，Redis 缓存动态和互动计数。Canal 订阅 outbox 表的变更，后端投递 Kafka 消息。Elasticsearch 提供搜索。
- 图片与正文由后端读写阿里云 OSS。摘要和文章问答会将所需内容发给 DeepSeek，调用和存储可能产生费用。

## Windows 首次部署

准备 Docker Desktop、JDK 21、Maven、Node.js、npm 和 Python 3.10+，运行 python -m pip install PyYAML。
复制 .env.example 为 .env，填写 OSS_BUCKET 和对应地域的 OSS_ENDPOINT。新环境默认使用独立的空数据库。
在 .local/docker-secrets/ 下分别创建以下文件，凭据文件仅放对应的值，不加引号或末尾换行。

| 文件 | 内容 |
| --- | --- |
| mysql-root | MySQL 管理密码 |
| spring.datasource.password | MySQL 应用密码 |
| canal-db | Canal 同步密码，建议随机生成长十六进制字符串 |
| oss.access-key-id 和 oss.access-key-secret | 对项目目录有读写权限的 OSS 凭据 |
| spring.ai.deepseek.api-key | DeepSeek API 密钥 |
| private.pem 和 public.pem | JWT 签名用的独立 RSA 密钥对，私钥采用 PKCS#8 格式 |

在项目根目录执行 rebuild-docker.cmd。首次构建需联网拉取依赖和镜像。
启动后访问 [ThreadHub](http://127.0.0.1:5178/)，日常启动运行 `start-docker.cmd`，停止运行 `stop-docker.cmd`。
本地配置、密钥、用户数据和构建产物均不应提交到仓库。
