# 运行镜像：仅复制本地 ./build.sh 生成的后端可执行 jar
FROM eclipse-temurin:25-jre

WORKDIR /app
COPY build/tasks/_backend_executableJarJvm/backend-jvm-executable.jar /app/backend.jar

EXPOSE 8081

ENTRYPOINT ["java", "-jar", "/app/backend.jar"]
