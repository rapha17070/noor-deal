FROM maven:3.9-eclipse-temurin-21
WORKDIR /app
COPY pom.xml .
COPY src ./src
COPY public ./public
COPY uploads ./uploads
EXPOSE 8080
ENV PORT=8080
CMD ["mvn", "compile", "exec:java", "-Dexec.mainClass=com.saas.core.Application"]
