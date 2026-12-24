# server

This project uses Quarkus, the Supersonic Subatomic Java Framework.

If you want to learn more about Quarkus, please visit its website: <https://quarkus.io/>.

## Configuration in production

The server reads these environment variables in the `prod` profile and does not start when one is missing. Dev and test need none of them: Dev Services starts PostgreSQL, smallrye-jwt generates a JWT key pair in memory, and the mailer keeps every email in its mock mailbox.

| Variable | What it is |
|---|---|
| `QUARKUS_DATASOURCE_JDBC_URL`, `QUARKUS_DATASOURCE_USERNAME`, `QUARKUS_DATASOURCE_PASSWORD` | The PostgreSQL database |
| `JWT_PRIVATE_KEY` | The RSA private key (PKCS#8, 2048 bits or more) that signs the access tokens |
| `JWT_PUBLIC_KEY` | Its public key, which verifies them |
| `SMTP_HOST`, `SMTP_PORT` | The SMTP server that sends the manager's sign-up and password reset codes. The connection must upgrade with STARTTLS, so use the submission port (587) |
| `SMTP_USERNAME`, `SMTP_PASSWORD` | The SMTP login. The server refuses to send when the SMTP server does not ask for it |
| `SMTP_FROM` | The sender address of the emails |
| `MANAGER_INSTALL_CODE` | Optional. The install code of the manager sign-up, in place of the one the server generates and logs at startup while no manager exists. Never logged |

Each key can be the PEM text or the base64 between the PEM lines, on one line. Generate a pair with:

```shell script
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt-private.pem
openssl pkey -in jwt-private.pem -pubout -out jwt-public.pem
```

Keep both files out of the repository (`security.md`). Changing the pair signs out every device at the next request: their tokens no longer verify.

In dev mode the emails go to Mailpit (`docs/dev-environment.md`). The mock mailbox of the tests prints nothing: the mailer's own log line names the recipient and quotes the body, so its category `quarkus-mailer` is kept at WARN in every profile (`application.properties`).

At the restaurant these variables come from `infra/.env` through `infra/docker-compose.yml`, which builds the image from `server/Dockerfile` (`docs/deployment.md`). That Dockerfile runs Gradle inside Docker and has its own ignore file, `Dockerfile.dockerignore`; the `.dockerignore` of this directory serves `src/main/docker/Dockerfile.jvm`, which copies a `build/` made outside Docker.

## Running the application in dev mode

You can run your application in dev mode that enables live coding using:

```shell script
./gradlew quarkusDev
```

> **_NOTE:_**  Quarkus now ships with a Dev UI, which is available in dev mode only at <http://localhost:8080/q/dev/>.

## Packaging and running the application

The application can be packaged using:

```shell script
./gradlew build
```

It produces the `quarkus-run.jar` file in the `build/quarkus-app/` directory.
Be aware that it’s not an _über-jar_ as the dependencies are copied into the `build/quarkus-app/lib/` directory.

The application is now runnable using `java -jar build/quarkus-app/quarkus-run.jar`.

If you want to build an _über-jar_, execute the following command:

```shell script
./gradlew build -Dquarkus.package.jar.type=uber-jar
```

The application, packaged as an _über-jar_, is now runnable using `java -jar build/*-runner.jar`.

## Creating a native executable

You can create a native executable using:

```shell script
./gradlew build -Dquarkus.native.enabled=true
```

Or, if you don't have GraalVM installed, you can run the native executable build in a container using:

```shell script
./gradlew build -Dquarkus.native.enabled=true -Dquarkus.native.container-build=true
```

You can then execute your native executable with: `./build/server-1.0.0-SNAPSHOT-runner`

If you want to learn more about building native executables, please consult <https://quarkus.io/guides/gradle-tooling>.

## Related Guides

- Flyway ([guide](https://quarkus.io/guides/flyway)): Handle your database schema migrations
- REST Jackson ([guide](https://quarkus.io/guides/rest#json-serialisation)): Jackson serialization support for Quarkus REST. This extension is not compatible with the quarkus-resteasy extension, or any of the extensions that depend on it
- Hibernate ORM with Panache ([guide](https://quarkus.io/guides/hibernate-orm-panache)): Simplified JPA/Hibernate data access layer with active record and repository patterns
- SmallRye JWT ([guide](https://quarkus.io/guides/security-jwt)): Secure your applications with JSON Web Token
- SmallRye Health ([guide](https://quarkus.io/guides/smallrye-health)): Monitor service health
- JDBC Driver - PostgreSQL ([guide](https://quarkus.io/guides/datasource)): Connect to the PostgreSQL database via JDBC
