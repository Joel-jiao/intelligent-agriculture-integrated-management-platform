# 后端镜像：maven 构建 → JRE 21 运行
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# 先拉依赖，利用层缓存
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# 非 root 运行
RUN addgroup -S app && adduser -S app -G app
COPY --from=build /build/target/*.jar app.jar
# 文件二进制本地存储目录（compose 用命名卷挂载到这里），必须在切换用户前创建并授权
RUN mkdir -p /app/uploads && chown -R app:app /app
USER app

EXPOSE 3001
HEALTHCHECK --interval=30s --timeout=3s --start-period=40s \
  CMD wget -q -O /dev/null http://127.0.0.1:3001/api/v1/system/info || exit 1

# 生产环境必须通过环境变量注入 AUTH_SECRET / DB_* ，并关闭演示种子
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
