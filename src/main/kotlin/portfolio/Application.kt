package portfolio

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.engine.embeddedServer
import io.ktor.server.html.respondHtml
import io.ktor.server.http.content.staticResources
import io.ktor.server.netty.Netty
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.hours

class Services(val config: Config, val db: Database, val mailer: Mailer)

// takes config from .env, starts netty
fun main() {
    val config = Config.fromEnv()
    embeddedServer(Netty, port = config.port, host = "0.0.0.0") { module(config) }
        .start(wait = true)
}

// sets up database and mailer,
// routes to the main page, with auth, likes, and admin routes,
// and grabs static resources.
fun Application.module(config: Config) {
    val db = Database(config)
    db.migrate()
    seedIfEmpty(db)
    val s = Services(config, db, Mailer(config))

    // drop expired magic links/sessions on start and every few hours
    launch {
        while (isActive) {
            runCatching { db.query { it.select("SELECT purge_expired_auth()") { } } }
            delay(6.hours)
        }
    }

    routing {
        get("/") {
            val user = call.currentUser(db)
            val projects = db.query { ProjectRepo.list(it, user?.id, onlyPublished = true) }
            call.respondHtml(HttpStatusCode.OK) { portfolioPage(projects, user) }
        }

        authRoutes(s)
        likeRoutes(s)
        adminRoutes(s)

        // styles.css, sidenav.js, scroll-scrubber.js, likes.js, images/, videos/
        staticResources("/", "static", index = null)
    }
}
