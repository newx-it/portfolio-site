package portfolio

import io.ktor.http.Parameters
import java.sql.Connection
import java.util.UUID

data class ProjectLink(val label: String, val href: String)

// project class as shown on the site/admin list.
data class ProjectView(
    val id: Long,
    val slug: String,
    val title: String,
    val folder: String,
    val frameCount: Int,
    val descriptionHtml: String,
    val sortOrder: Int,
    val published: Boolean,
    val likeCount: Int,
    val likedByMe: Boolean,
    val links: List<ProjectLink>,
) {
    val anchor: String get() = "p-$slug"
}

// admin form input
data class ProjectForm(
    val title: String = "",
    val slug: String = "",
    val folder: String = "",
    val frameCount: String = "80",
    val sortOrder: String = "0",
    val published: Boolean = true,
    val descriptionHtml: String = "",
    val linksText: String = "",   // one per line: label | https://url
) {
    companion object {
        fun from(p: Parameters) = ProjectForm(
            title = p["title"].orEmpty().trim(),
            slug = p["slug"].orEmpty().trim().lowercase(),
            folder = p["folder"].orEmpty().trim(),
            frameCount = p["frameCount"].orEmpty().trim(),
            sortOrder = p["sortOrder"].orEmpty().trim(),
            published = p["published"] != null,
            descriptionHtml = p["descriptionHtml"].orEmpty(),
            linksText = p["linksText"].orEmpty(),
        )

        fun of(v: ProjectView) = ProjectForm(
            title = v.title,
            slug = v.slug,
            folder = v.folder,
            frameCount = v.frameCount.toString(),
            sortOrder = v.sortOrder.toString(),
            published = v.published,
            descriptionHtml = v.descriptionHtml,
            linksText = v.links.joinToString("\n") { "${it.label} | ${it.href}" },
        )
    }
}

// valid project class,
// only used after content is validated,
// required for the database
class ValidProject(
    val title: String,
    val slug: String,
    val folder: String,
    val frameCount: Int,
    val sortOrder: Int,
    val published: Boolean,
    val descriptionHtml: String,
    val links: List<ProjectLink>,
)

// class for "validated" projects
data class Validated(val project: ValidProject?, val errors: List<String>)

// regex for slugs, folders, and urls
private val SLUG_RE = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")
private val FOLDER_RE = Regex("^[A-Za-z0-9._-]+$")
private val URL_RE = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)

// validats projects
fun ProjectForm.validate(): Validated {
    val errors = mutableListOf<String>()
    if (title.isEmpty() || title.length > 120) errors += "title is required (max 120 characters)"
    if (!SLUG_RE.matches(slug) || slug.length > 60) errors += "slug must be lowercase letters, digits and dashes (e.g. my-project)"
    if (!FOLDER_RE.matches(folder) || folder.startsWith(".") || folder.length > 80) errors += "video folder may only contain letters, digits, . _ - (no slashes)"
    val frames = frameCount.toIntOrNull()
    if (frames == null || frames !in 1..2000) errors += "frame count must be a number from 1 to 2000"
    val order = sortOrder.toIntOrNull()
    if (order == null) errors += "sort order must be a whole number"

    val links = mutableListOf<ProjectLink>()
    linksText.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { i, line ->
        val bar = line.indexOf('|')
        val label = if (bar > 0) line.substring(0, bar).trim() else ""
        val href = if (bar > 0) line.substring(bar + 1).trim() else ""
        if (label.isEmpty() || !URL_RE.matches(href)) {
            errors += "link ${i + 1} must look like: label | https://example.com"
        } else {
            links += ProjectLink(label, href)
        }
    }

    if (errors.isNotEmpty() || frames == null || order == null) return Validated(null, errors)
    return Validated(ValidProject(title, slug, folder, frames, order, published, descriptionHtml, links), emptyList())
}

// interacts with the db allowing:
// saving
// loading
// updating
// and liking
object ProjectRepo {
    private val NOBODY = UUID(0L, 0L)   // blank "user" when checking likes to avoid errors

    fun list(c: Connection, viewer: UUID?, onlyPublished: Boolean): List<ProjectView> {
        val linksByProject = c.select(
            "SELECT project_id, label, href FROM project_links ORDER BY project_id, position, id"
        ) { Triple(it.getLong(1), it.getString(2), it.getString(3)) }
            .groupBy({ it.first }, { ProjectLink(it.second, it.third) })

        val where = if (onlyPublished) "WHERE p.is_published" else ""
        return c.select(
            """
            SELECT p.id, p.slug, p.title, p.folder, p.frame_count, p.description_html,
                   p.sort_order, p.is_published, p.like_count, (l.user_id IS NOT NULL) AS liked
            FROM projects p
            LEFT JOIN likes l ON l.project_id = p.id AND l.user_id = ?
            $where
            ORDER BY p.sort_order, p.id
            """.trimIndent(),
            viewer ?: NOBODY,
        ) { rs ->
            val id = rs.getLong(1)
            ProjectView(
                id = id,
                slug = rs.getString(2),
                title = rs.getString(3),
                folder = rs.getString(4),
                frameCount = rs.getInt(5),
                descriptionHtml = rs.getString(6),
                sortOrder = rs.getInt(7),
                published = rs.getBoolean(8),
                likeCount = rs.getInt(9),
                likedByMe = rs.getBoolean(10),
                links = linksByProject[id].orEmpty(),
            )
        }
    }

    fun find(c: Connection, id: Long): ProjectView? =
        list(c, null, onlyPublished = false).firstOrNull { it.id == id }

    fun publishedSlug(c: Connection, id: Long): String? =
        c.select("SELECT slug FROM projects WHERE id = ? AND is_published", id) { it.getString(1) }.firstOrNull()

    fun create(c: Connection, v: ValidProject, createdBy: UUID?): Long {
        val id = c.select(
            """
            INSERT INTO projects (slug, title, folder, frame_count, description_html, sort_order, is_published, created_by)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
            """.trimIndent(),
            v.slug, v.title, v.folder, v.frameCount, v.descriptionHtml, v.sortOrder, v.published, createdBy,
        ) { it.getLong(1) }.first()
        replaceLinks(c, id, v.links)
        return id
    }

    fun update(c: Connection, id: Long, v: ValidProject): Boolean {
        val changed = c.update(
            """
            UPDATE projects SET slug = ?, title = ?, folder = ?, frame_count = ?,
                   description_html = ?, sort_order = ?, is_published = ?
            WHERE id = ?
            """.trimIndent(),
            v.slug, v.title, v.folder, v.frameCount, v.descriptionHtml, v.sortOrder, v.published, id,
        )
        if (changed == 0) return false
        replaceLinks(c, id, v.links)
        return true
    }

    fun delete(c: Connection, id: Long): Boolean =
        c.update("DELETE FROM projects WHERE id = ?", id) > 0

    private fun replaceLinks(c: Connection, projectId: Long, links: List<ProjectLink>) {
        c.update("DELETE FROM project_links WHERE project_id = ?", projectId)
        links.forEachIndexed { i, l ->
            c.update(
                "INSERT INTO project_links (project_id, label, href, position) VALUES (?, ?, ?, ?)",
                projectId, l.label, l.href, i,
            )
        }
    }

    /** Toggles the like and returns (liked now?, new total). */
    fun toggleLike(c: Connection, userId: UUID, projectId: Long): Pair<Boolean, Int> {
        val removed = c.update("DELETE FROM likes WHERE user_id = ? AND project_id = ?", userId, projectId)
        val liked = if (removed == 0) {
            c.update("INSERT INTO likes (user_id, project_id) VALUES (?, ?) ON CONFLICT DO NOTHING", userId, projectId)
            true
        } else false
        val count = c.select("SELECT like_count FROM projects WHERE id = ?", projectId) { it.getInt(1) }.first()
        return liked to count
    }
}

// adds the two projects that used to be hardcoded in Pages.kt into the database.
// only runs on the first run
fun seedIfEmpty(db: Database) {
    db.txBlocking<Unit> { c ->
        val n = c.select("SELECT count(*) FROM projects") { it.getInt(1) }.first()
        if (n > 0) return@txBlocking

        ProjectRepo.create(
            c,
            ValidProject(
                title = "palindrome", slug = "palindrome", folder = "palindrome", frameCount = 80,
                sortOrder = 10, published = true,
                descriptionHtml =
                    "A discrete 2x5+2 matrix, designed to be initially confusing but elegant once understood. " +
                    "This keyboard uses a layout loosely based on night for alphas, with the top row moved to the bottom " +
                    "and the bottom row as vertical combos. designed by me, with a pcb commissioned from " +
                    "<a href=\"https://quark.works/\" target=\"_blank\">Quark.</a><br><br>" +
                    "I designed this keyboard to be dense, portable, and usable (at least for me). It accomplishes many of " +
                    "these goals, and is my current daily driver. Initially meant to use split ESB protocol instead of " +
                    "standard Bluetooth interconnect, it has batteries that are 100% overkill, but because of the tenting, " +
                    "slimness is not an issue and the obscene battery life is actually quite convenient. <br>",
                links = listOf(
                    ProjectLink("zmk keymap", "https://github.com/newx-it/newx-zmk-config/blob/master/config/palindrome.keymap"),
                    ProjectLink("zmk module", "https://github.com/newx-it/palindrome-zmk-config"),
                ),
            ),
            null,
        )
        ProjectRepo.create(
            c,
            ValidProject(
                title = "le broke", slug = "le-broke", folder = "le-broke", frameCount = 80,
                sortOrder = 20, published = true,
                descriptionHtml =
                    "Intended to be an ultra-cheap simulacrum of the popular Le Chiffre from JLW Keyboards, this keyboard " +
                    "uses a two part pcb, with each half a mirror of the other. Using some smart routing tricks, including " +
                    "a J-Duplex matrix (bi-directional matrix scanning) and physically attaching the pieces with the " +
                    "arduino-style nice!nano nrf board, I was able to make this keyboard fit JLCPCB's 100x100mm \$2 PCB deal, " +
                    "meaning you could order the minimum 5pcs for just 2 dollars. While this doesn't make the other " +
                    "necessary parts cheaper, it cuts off a good portion of the cost.<br>",
                links = listOf(
                    ProjectLink("hardware", "https://github.com/newx-it/le-broke"),
                    ProjectLink("zmk module", "https://github.com/newx-it/zmk-keyboard-lebroke"),
                ),
            ),
            null,
        )
    }
}
