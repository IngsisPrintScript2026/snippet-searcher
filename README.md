# snippet-service-Ingsis

## Deploy

| Entorno | URL | Rama |
|---|---|---|
| Producción | https://snippetprod.duckdns.org | `main` |
| Desarrollo | https://snippetdev.duckdns.org | `dev` |

La API de este servicio se publica detrás del reverse proxy en `/snippet-service/`
(por ejemplo `https://snippetprod.duckdns.org/snippet-service/snippet/filter`).
Infra, VMs y SLO: [snippet-searcher-infra](https://github.com/IngsisPrintScript2026/snippet-searcher-infra).
Ejecutar para levantar:
- azurite local: docker run -p 10000:10000 -p 10001:10001 mcr.microsoft.com/azure-storage/azurite


- docker: docker-compose up 
- spring: ./gradlew bootRun
- builds: ./gradlew build
- formater; ./gradlew spotlessApply
- hooks: ./gradlew installGitHooks (core.hooksPath = .githooks: pre-commit y pre-push, como en PrintScript)

Checkear:
- spotlessCheck: ./gradlew spotlessCheck


Instalar:
- azurite: npm install -g azurite

El Repositorio detecta Name (String guardado con formato Text) como si estuviera guardado en bytea y no se le puede hacer un LOWER(), asi que pateamos la query al service



![img.png](img.png)
