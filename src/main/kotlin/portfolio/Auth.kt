package portfolio

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.html.respondHtml
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.util.date.GMTDate
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

const val SESSION_COOKIE = "session"
private const val SESSION_DAYS = 30

// token object
object Tokens {
    private val rng = SecureRandom()

    fun newToken(): String {
        val bytes = ByteArray(32)
        rng.nextBytes(bytes)
        return Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(bytes)
    }

    fun hash(token: String): ByteArray =
        MessageDigest.getInstance("SHA-256")
            .digest(token.toByteArray())

    fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }
}

// url encoder for mailer
fun urlEncode(s: String): String =
    URLEncoder.encode(s, Charsets.UTF_8)

// just general safety 
// prevents external domains being injected and backslash tricks
fun safeNext(raw: String?): String =
    if (
        raw != null &&
        raw.startsWith("/") &&
        !raw.startsWith("//") &&
        !raw.contains('\\')
    ) raw else "/"

// user class
class CurrentUser(
    val id: UUID,
    val email: String,
    val isAdmin: Boolean,
    sessionToken: String
) {
    val csrf: String =
        Tokens.hex(Tokens.hash("$sessionToken:csrf"))

    fun csrfOk(supplied: String?): Boolean =
        supplied != null &&
        MessageDigest.isEqual(
            supplied.toByteArray(),
            csrf.toByteArray()
        )
}

// verifies user using session cookie
suspend fun ApplicationCall.currentUser(
    db: Database
): CurrentUser? {
    val token = request.cookies[SESSION_COOKIE]
        ?: return null

    return db.query { c ->
        c.select(
            """
            SELECT u.id, u.email::text, u.is_admin
            FROM sessions s
            JOIN users u ON u.id = s.user_id
            WHERE s.token_hash = ?
              AND s.expires_at > now()
            """.trimIndent(),
            Tokens.hash(token)
        ) { rs ->
            CurrentUser(
                rs.getObject(1, UUID::class.java),
                rs.getString(2),
                rs.getBoolean(3),
                token
            )
        }.firstOrNull()
    }
}

// checks if user is logged in and admin
suspend fun ApplicationCall.requireAdmin(
    s: Services,
    returnTo: String
): CurrentUser? {
    val user = currentUser(s.db)

    if (user == null) {
        respondRedirect(
            "/login?next=" + urlEncode(safeNext(returnTo))
        )
        return null
    }

    if (!user.isAdmin) {
        respondText(
            "forbidden",
            status = HttpStatusCode.Forbidden
        )
        return null
    }

    return user
}

// sets the session cookie
private fun ApplicationCall.setSessionCookie(
    config: Config,
    token: String
) {
    response.cookies.append(
        name = SESSION_COOKIE,
        value = token,
        maxAge = 60L * 60 * 24 * SESSION_DAYS,
        path = "/",
        secure = config.secureCookies,
        httpOnly = true,
        extensions = mapOf("SameSite" to "Lax")
    )
}

// clears the session cookie
private fun ApplicationCall.clearSessionCookie(
    config: Config
) {
    response.cookies.append(
        name = SESSION_COOKIE,
        value = "",
        maxAge = 0L,
        expires = GMTDate.START,
        path = "/",
        secure = config.secureCookies,
        httpOnly = true,
        extensions = mapOf("SameSite" to "Lax")
    )
}

// uses /login and /auth/verify to: 
// create a ONE TIME token, 
// send a link, 
// store the token hashed,
// uses the safeNext fun to secure,
// and requires csrf to logout
fun Route.authRoutes(s: Services) {

	// shows the login form,
	// or skips it if already logged in
    get("/login") {
        val next = safeNext(
            call.request.queryParameters["next"]
        )

        if (call.currentUser(s.db) != null) {
            call.respondRedirect(next)
            return@get
        }

        call.respondHtml {
            loginPage(next)
        }
    }

	// reads the form for the email,
	// validates it,
	// creates a login token,
	// encrypts it and saves it,
	// makes and sends a magic link,
	// and tells the user to check their inbox
    post("/login") {
        val params = call.receiveParameters()

        val email = params["email"]
            .orEmpty()
            .trim()
            .lowercase()

        val next = safeNext(params["next"])

        if (
            email.isBlank() ||
            !Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
                .matches(email)
        ) {
            call.respondHtml(HttpStatusCode.BadRequest) {
                loginPage(
                    next,
                    error = "that doesn't look like an email address"
                )
            }
            return@post
        }

        val token = Tokens.newToken()

        s.db.query { c ->
            c.update(
                """
                INSERT INTO magic_links (email, token_hash)
                VALUES (?::citext, ?)
                """.trimIndent(),
                email,
                Tokens.hash(token)
            )
        }

        val link =
            "${s.config.baseUrl}/auth/verify" +
            "?token=$token&next=${urlEncode(next)}"

        s.mailer.sendMagicLink(email, link)

        call.respondHtml {
            checkEmailPage(email)
        }
    }

	// shows the verification page 
	// allows the user to click to verify
    get("/auth/verify") {
        val token =
            call.request.queryParameters["token"].orEmpty()

        val next = safeNext(
            call.request.queryParameters["next"]
        )

        call.respondHtml {
            verifyPage(token, next)
        }
    }

	// reads token and requested page,
	// validates token and removes it,
	// prevents bad links,
	// creates OR updates the user,
	// starts the session,
	// logs in and redirects
    post("/auth/verify") {
        val params = call.receiveParameters()

        val token = params["token"].orEmpty()
        val next = safeNext(params["next"])

        val sessionToken: String? = s.db.tx { c ->

            val email = c.select(
                """
                UPDATE magic_links
                SET consumed_at = now()
                WHERE token_hash = ?
                  AND consumed_at IS NULL
                  AND expires_at > now()
                RETURNING email::text
                """.trimIndent(),
                Tokens.hash(token)
            ) { rs ->
                rs.getString(1)
            }.firstOrNull()

            if (email == null) {
                return@tx null
            }

            val isAdmin =
                email in s.config.adminEmails

            val userId = c.select(
                """
                INSERT INTO users
                    (email, is_admin, last_login_at)
                VALUES
                    (?::citext, ?, now())
                ON CONFLICT (email)
                DO UPDATE SET
                    last_login_at = now(),
                    is_admin =
                        users.is_admin OR EXCLUDED.is_admin
                RETURNING id
                """.trimIndent(),
                email,
                isAdmin
            ) { rs ->
                rs.getObject(1, UUID::class.java)
            }.first()

            val newSession = Tokens.newToken()

            c.update(
                """
                INSERT INTO sessions
                    (user_id, token_hash)
                VALUES
                    (?, ?)
                """.trimIndent(),
                userId,
                Tokens.hash(newSession)
            )

            newSession
        }

        if (sessionToken == null) {
            call.respondHtml(HttpStatusCode.BadRequest) {
                messagePage(
                    "link expired",
                    "that sign-in link is invalid, expired, or was already used.",
                    "/login",
                    "get a new one"
                )
            }
            return@post
        }

        call.setSessionCookie(
            s.config,
            sessionToken
        )

        call.respondRedirect(next)
    }

	// verifies the user,
	// deletes the session,
	// deletes the cookie,
	// redirects to homepage
    post("/logout") {
        val user = call.currentUser(s.db)
        val params = call.receiveParameters()

        if (
            user != null &&
            user.csrfOk(params["csrf"])
        ) {
            call.request.cookies[SESSION_COOKIE]
                ?.let { token ->
                    s.db.query { c ->
                        c.update(
                            "DELETE FROM sessions WHERE token_hash = ?",
                            Tokens.hash(token)
                        )
                    }
                }

            call.clearSessionCookie(s.config)
        }

        call.respondRedirect("/")
    }
}
