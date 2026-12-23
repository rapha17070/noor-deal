FROM maven:3.9-eclipse-temurin-21
WORKDIR /app
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src ./src
COPY public ./public
COPY uploads ./uploads
RUN mvn -B -DskipTests package
EXPOSE 8080
CMD ["mvn", "-B", "exec:java", "-Dexec.mainClass=com.saas.core.Application"]
