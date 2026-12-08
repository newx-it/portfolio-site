package portfolio

import kotlinx.html.*

// general flowcontent function
private fun FlowContent.field(text: String, hint: String? = null, control: FlowContent.() -> Unit) {
    div(classes = "field") {
        label { +text }
        control()
        if (hint != null) p(classes = "hint") { +hint }
    }
}

// admin page listing projects
fun HTML.adminListPage(user: CurrentUser, projects: List<ProjectView>) = simplePage("admin", wide = true) {
    h2 { +"admin page" }
    p {
        a(href = "/admin/projects/new") { +"add new project" }
        +" - "
        a(href = "/") { +"return to site" }
    }
    table(classes = "admin-table") {
        thead {
            tr {
                th { +"title" }
                th { +"slug" }
                th { +"status" }
                th { +"likes" }
                th {}
            }
        }
        tbody {
            projects.forEach { pr ->
                tr {
                    td { +pr.title }
                    td { +pr.slug }
                    td { +(if (pr.published) "published" else "draft") }
                    td { +pr.likeCount.toString() }
                    td { a(href = "/admin/projects/${pr.id}/edit") { +"edit" } }
                }
            }
        }
    }
}

// add or edit project page
fun HTML.projectFormPage(user: CurrentUser, values: ProjectForm, id: Long?, errors: List<String>) =
    simplePage(if (id == null) "new project" else "edit project", wide = true) {
        h2 { +(if (id == null) "new project" else "edit project") }
        errors.forEach { msg -> p(classes = "error") { +msg } }

        form(action = if (id == null) "/admin/projects" else "/admin/projects/$id", method = FormMethod.post) {
            input(type = InputType.hidden, name = "csrf") { value = user.csrf }

            field("title") {
                input(type = InputType.text, name = "title") { value = values.title; required = true }
            }
            field("slug", "lowercase, dashes only.") {
                input(type = InputType.text, name = "slug") { value = values.slug; required = true }
            }
            field("video folder", "folder name under /videos holding frame_0001.png, frame_0002.png, etc.") {
                input(type = InputType.text, name = "folder") { value = values.folder; required = true }
            }
            field("frame count", "how many frame_NNNN.png files the folder has. generally try to use 80.") {
                input(type = InputType.number, name = "frameCount") { value = values.frameCount; required = true }
            }
            field("sort order", "lower numbers appear first") {
                input(type = InputType.number, name = "sortOrder") { value = values.sortOrder; required = true }
            }
            field("description") {
                textArea(rows = "5") {
                    name = "descriptionHtml"
                    +values.descriptionHtml
                }
            }
            field("links", "one per line") {
                textArea(rows = "5") {
                    name = "linksText"
                    +values.linksText
                }
            }
            div(classes = "field") {
                label {
                    input(type = InputType.checkBox, name = "published") { checked = values.published }
                    +" published"
                }
            }

            button(type = ButtonType.submit) { +"save" }
            +" "
            a(href = "/admin") { +"cancel" }
        }

		//if id !null, allows deletion and requires confirmation
        if (id != null) {
            hr()
            form(action = "/admin/projects/$id/delete", method = FormMethod.post) {
                attributes["onsubmit"] = "return confirm('delete this project?')"
                input(type = InputType.hidden, name = "csrf") { value = user.csrf }
                button(type = ButtonType.submit, classes = "danger") { +"delete project" }
            }
        }
    }
