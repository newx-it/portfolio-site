# newx portfolio site

to run locally:

```
sudo docker compose up -d
source .env && ./gradlew run
```

then visit http://localhost:8080

## tech stack
kotlin,

kotlin.x HTML DSL,

ktor server framework,

postgres+jdbc database in docker,

jakarta mail api,

fetch api.

## details
tables are created automatically on startup from `src/main/resources/db/schema.sql`

two default projects are copied into the database the first time it is empty.

sign into the admin account (from `.env`) to get an admin page link.

## possible future extensions 
| feature 				 |
|------------------------|
| posts from other users |
| separate blog page 	 |
| in-page image uploads	 |
| live update post search |
| preset and custom themes |


## environment variables

| variable                         | default                                      | notes                                                                  |
|----------------------------------|----------------------------------------------|------------------------------------------------------------------------|
| `PORT`                           | `8080`                                       |                                                                        |
| `BASE_URL`                       | `http://localhost:8080`                      | public url, used in emailed links. 									   |
| `DATABASE_URL`                   | `jdbc:postgresql://localhost:5432/portfolio` |                                                                        |
| `DB_USER` / `DB_PASSWORD`        | `postgres` / none                            |                                                                        |
| `ADMIN_EMAILS`                   | none                                         | comma separated, these emails become admins when they sign in          |
| `SMTP_HOST`                      | none                                         | unset = dev mode (links printed)                                       |
| `SMTP_PORT`                      | `587`                                        |                                                                        |
| `SMTP_USER` / `SMTP_PASSWORD`    | none                                         |  													   				   |
| `MAIL_FROM`                      | `portfolio <no-reply@localhost>`             | 	                          						   	  		       |

## layout:

- `Application.kt` - server, startup, `/`
- `Auth.kt` - magic links, sessions, csrf, login routes
- `Likes.kt` - POST /projects/{id}/like
- `Admin.kt` - /admin routes
- `AdminPages.kt` - /admin forms
- `Projects.kt` - project model, validation, SQL
- `Pages.kt` - public page + login pages
- `Database.kt` - database methods
- `Config.kt` - config settings, uses `.env`
- `Mailer.kt` - email routes and methods
- `src/main/resources/static/` - `styles.css`, JS, images, etc.

## erd:

![er diagram](db-erd.jpg)

## endpoint chart:

![endpoint chart](endpoint-chart.jpg)
