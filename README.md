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

## Elasticsearch 中文搜索

Docker 镜像使用 Elasticsearch 9.4.3 和同版本的 [INFINI Labs analysis-ik](https://github.com/infinilabs/analysis-ik)。构建时校验插件包的 SHA-256。升级 ES 时需同步更新插件版本、校验值和 Compose 镜像标签。

[文章索引配置](backend/src/main/resources/search/content-index.json)由后端打包，也以只读方式挂载到 ES 容器。标题、正文、摘要使用 `ik_max_word` 建索引、`ik_smart` 查询。标签使用精确匹配，标题补全保留 `completion`。首次部署用 `rebuild-docker.cmd` 构建镜像，后端会在回灌前创建并检查索引。独立运行后端时，也需在每个 ES 节点安装匹配版本的 IK。

### 已有 CJK 索引升级

已有倒排索引需要重建。后端启动时会拒绝分词配置不匹配的文章索引。已经迁移完成的环境直接使用 `start-docker.cmd`，无需再次复制。

以下步骤适合单机 Docker 环境，在同一 ES 数据卷中创建一个新索引。先备份数据，保留原 `CONTENT_INDEX` 和数据卷。迁移期间暂停其他索引写入。已有独立 IK 数据卷的环境也可用本机 `.env` 中的 `ES_DATA_VOLUME` 指定卷名，其他服务的卷不受影响。

1. 在仓库根目录用 PowerShell 构建 IK 镜像并启动 ES，暂不启动新后端。每条命令成功后再继续。

   ```powershell
   docker compose build elasticsearch
   docker compose stop backend
   docker compose up -d --no-deps --wait elasticsearch
   ```

2. 读取旧索引名，用共用映射创建一个未使用的新索引，并复制原文档。若创建失败请停止，避免写入已有索引。

   ```powershell
   $old = (docker compose exec -T elasticsearch printenv CONTENT_INDEX).Trim()
   if ($old -notmatch '^[a-z0-9][a-z0-9_.-]*$') { throw 'Check CONTENT_INDEX' }
   $new = "$old-ik-v1"
   docker compose exec -T elasticsearch curl -fsS -X PUT "localhost:9200/$new" -H 'Content-Type: application/json' --data-binary '@/opt/threadhub-mapping.json'
   if ($LASTEXITCODE) { throw 'Index creation failed' }
   docker compose exec -T elasticsearch curl -fsS -X POST "localhost:9200/$old/_refresh"
   if ($LASTEXITCODE) { throw 'Refresh failed' }
   $body = @{source=@{index=$old}; dest=@{index=$new; op_type='create'}} | ConvertTo-Json -Compress
   $body | docker compose exec -T elasticsearch curl -fsS -X POST 'localhost:9200/_reindex?refresh=true' -H 'Content-Type: application/json' --data-binary '@-'
   docker compose exec -T elasticsearch curl -fsS "localhost:9200/_cat/indices/${old},${new}?h=index,docs.count"
   ```

3. 核对 `failures` 为空、`created` 等于 `total`、新旧文档数量相同，再把 `.env` 的 `CONTENT_INDEX` 改为 `$new` 对应的实际名称，执行 `rebuild-docker.cmd`。核验搜索、联想和服务健康状态后恢复写入。
4. 如需回退，暂停写入，将原索引名或卷名与原版后端一起恢复。切换后产生的新变更需要另行同步，避免丢失更新。
