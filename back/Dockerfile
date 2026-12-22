FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q dependency:go-offline -B
COPY src ./src
RUN mvn -q clean package -DskipTests

FROM eclipse-temurin:17-jre
# Usuario sin privilegios para correr la API. El jar queda de root (644): lo puede leer pero no modificar.
# Tomcat usa /tmp para sus archivos temporales, que sigue siendo escribible.
RUN groupadd --system --gid 10001 deporshop \
    && useradd --system --uid 10001 --gid deporshop --no-create-home --shell /usr/sbin/nologin deporshop
WORKDIR /app
COPY --from=build /app/target/deporshop-api-*.jar app.jar
USER deporshop
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
