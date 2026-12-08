package portfolio

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.post

fun Route.likeRoutes(s: Services) {

    // toggles the signed-in user's like.
    // works as a plain form post, redirecting back,
    // and calls from likes.js, returning json.
    post("/projects/{id}/like") {
        val id = call.parameters["id"]?.toLongOrNull()
        val params = call.receiveParameters()
        val wantsJson = call.request.headers["Accept"]?.contains("application/json") == true

        val slug = id?.let { pid -> s.db.query { ProjectRepo.publishedSlug(it, pid) } }
        if (id == null || slug == null) {
            call.respondText("not found", status = HttpStatusCode.NotFound)
            return@post
        }

        val user = call.currentUser(s.db)
        if (user == null) {
            if (wantsJson) {
                call.respondText("""{"error":"login"}""", ContentType.Application.Json, HttpStatusCode.Unauthorized)
            } else {
                call.respondRedirect("/login?next=" + urlEncode("/#p-$slug"))
            }
            return@post
        }
        if (!user.csrfOk(params["csrf"])) {
            call.respondText("bad csrf token", status = HttpStatusCode.Forbidden)
            return@post
        }

        val (liked, count) = s.db.tx { ProjectRepo.toggleLike(it, user.id, id) }

        if (wantsJson) {
            call.respondText("""{"liked":$liked,"count":$count}""", ContentType.Application.Json)
        } else {
            call.respondRedirect("/#p-$slug")
        }
    }
}
