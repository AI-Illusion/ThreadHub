FROM eclipse-temurin:21-jre
WORKDIR /app
COPY app.jar /app/app.jar
USER 10001:10001
ENTRYPOINT ["java","-Xms96m","-Xmx384m","-XX:ActiveProcessorCount=3","-Dfile.encoding=UTF-8","-jar","/app/app.jar"]
