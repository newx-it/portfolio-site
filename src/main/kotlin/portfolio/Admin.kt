package portfolio

import io.ktor.http.HttpStatusCode
import io.ktor.server.html.respondHtml
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import java.sql.SQLException

private const val UNIQUE_VIOLATION = "23505"

fun Route.adminRoutes(s: Services) {
    route("/admin") {

		// verifies that user is admin,
		// gets projects table for editing if true,
		// then responds with admin list page
        get {
            val user = call.requireAdmin(s, "/admin") ?: return@get
            val projects = s.db.query { ProjectRepo.list(it, null, onlyPublished = false) }
            call.respondHtml(HttpStatusCode.OK) { adminListPage(user, projects) }
        }

		// verifies that user is admin,
		// then responds with the new project page
        get("/projects/new") {
            val user = call.requireAdmin(s, "/admin/projects/new") ?: return@get
            call.respondHtml(HttpStatusCode.OK) { projectFormPage(user, ProjectForm(), null, emptyList()) }
        }

		// verifies that user is admin,
		// then checks the csrf token, 
		// and handles authentication issues and slug errors
        post("/projects") {
            val user = call.requireAdmin(s, "/admin") ?: return@post
            val params = call.receiveParameters()
            if (!user.csrfOk(params["csrf"])) {
                call.respondText("bad csrf token", status = HttpStatusCode.Forbidden)
                return@post
            }
            val form = ProjectForm.from(params)
            val (valid, errors) = form.validate()
            if (valid == null) {
                call.respondHtml(HttpStatusCode.BadRequest) { projectFormPage(user, form, null, errors) }
                return@post
            }
            try {
                s.db.tx { ProjectRepo.create(it, valid, user.id) }
                call.respondRedirect("/admin")
            } catch (e: SQLException) {
                if (e.sqlState != UNIQUE_VIOLATION) throw e
                call.respondHtml(HttpStatusCode.Conflict) {
                    projectFormPage(user, form, null, listOf("that slug is already used by another project"))
                }
            }
        }

		// verifies that user is admin,
		// gets project by it's id,
		// ensures the project can be found,
		// then responds with the project edit page
        get("/projects/{id}/edit") {
            val id = call.parameters["id"]?.toLongOrNull()
			val user = call.requireAdmin(s, "/admin/projects/${id ?: 0}/edit") ?: return@get
            val project = id?.let { pid -> s.db.query { ProjectRepo.find(it, pid) } }
            if (id == null || project == null) {
                call.respondText("not found", status = HttpStatusCode.NotFound)
                return@get
            }
            call.respondHtml(HttpStatusCode.OK) { projectFormPage(user, ProjectForm.of(project), id, emptyList()) }
        }

		// verifies that user is admin,
		// gets the project id,
		// handles errors (csrf bad, id not found, reused slug)
		// similar to post("/projects") in that it is not a viewable page on its own, but has subpages
        post("/projects/{id}") {
			val user = call.requireAdmin(s, "/admin") ?: return@post
            val id = call.parameters["id"]?.toLongOrNull()
            val params = call.receiveParameters()
            if (!user.csrfOk(params["csrf"])) {
                call.respondText("bad csrf token", status = HttpStatusCode.Forbidden)
                return@post
            }
            if (id == null) {
                call.respondText("not found", status = HttpStatusCode.NotFound)
                return@post
            }
            val form = ProjectForm.from(params)
            val (valid, errors) = form.validate()
            if (valid == null) {
                call.respondHtml(HttpStatusCode.BadRequest) { projectFormPage(user, form, id, errors) }
                return@post
            }
            try {
                val found = s.db.tx { ProjectRepo.update(it, id, valid) }
                if (found) call.respondRedirect("/admin")
                else call.respondText("not found", status = HttpStatusCode.NotFound)
            } catch (e: SQLException) {
                if (e.sqlState != UNIQUE_VIOLATION) throw e
                call.respondHtml(HttpStatusCode.Conflict) {
                    projectFormPage(user, form, id, listOf("that slug is already used by another project"))
                }
            }
        }

		// verifies that user is admin,
		// deletes the project in question
        post("/projects/{id}/delete") {
            val id = call.parameters["id"]?.toLongOrNull()
            val user = call.requireAdmin(s, "/admin") ?: return@post
            val params = call.receiveParameters()
            if (!user.csrfOk(params["csrf"])) {
                call.respondText("bad csrf token", status = HttpStatusCode.Forbidden)
                return@post
            }
            if (id != null) s.db.tx { ProjectRepo.delete(it, id) }
            call.respondRedirect("/admin")
        }
    }
}
