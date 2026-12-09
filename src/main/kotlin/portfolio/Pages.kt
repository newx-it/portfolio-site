package portfolio

import kotlinx.html.*

// link list macro
private fun FlowContent.externalLinks(links: List<ProjectLink>) {
    div {
        style = "text-align: center;"
        links.forEachIndexed { i, link ->
            if (i > 0) +" " // adds a space if there is more than 1 link
            a(href = link.href, target = "_blank") { +link.label } // link
        }
    }
}

// sign in/sign out strip in the top right
private fun FlowContent.authBar(user: CurrentUser?) {
    div(classes = "authbar") {
        if (user == null) {
            a(href = "/login?next=%2F") { +"sign in" }
        } else {
            span { +user.email }
            if (user.isAdmin) a(href = "/admin") { +"admin" }
            form(action = "/logout", method = FormMethod.post, classes = "inline") {
                input(type = InputType.hidden, name = "csrf") { value = user.csrf }
                button(type = ButtonType.submit, classes = "linkbtn") { +"sign out" }
            }
        }
    }
}

// like button. works without js, but likes.js upgrades it to fetch()
private fun FlowContent.likeButton(project: ProjectView, user: CurrentUser?) {
    div(classes = "like-row") {
        form(action = "/projects/${project.id}/like", method = FormMethod.post, classes = "like-form") {
            attributes["data-next"] = "/#${project.anchor}"
            input(type = InputType.hidden, name = "csrf") { value = user?.csrf.orEmpty() }
            button(type = ButtonType.submit, classes = if (project.likedByMe) "like-btn liked" else "like-btn") {
                attributes["aria-pressed"] = project.likedByMe.toString()
                attributes["title"] = if (user == null) "sign in to like" else "like"
                span(classes = "like-heart") { +(if (project.likedByMe) "\u2665" else "\u2661") }
                span(classes = "like-count") { +project.likeCount.toString() }
            }
        }
    }
}

// site page
fun HTML.portfolioPage(projects: List<ProjectView>, user: CurrentUser?) {
    lang = "en"

    head {
        meta(charset = "UTF-8")
        meta(name = "viewport", content = "width=device-width, initial-scale=1.0")
        meta(name = "description", content = "epic site devised for swag portfolio purposes by newx")
        title("newx - portfolio")
        link(rel = "stylesheet", href = "/styles.css")
        link(rel = "icon", type = "image/png", href = "/images/grinathy.png")
    }

    body {

        // sidenav
        div(classes = "sidenav") {
            id = "mysidenav"
            a(href = "javascript:void(0)", classes = "closebtn") {
                onClick = "closeNav()"
                +"\u00d7" // close button
            }

            projects.forEach { p ->
                a(href = "#${p.anchor}") { +p.title }
            }
        }

        // icon and sidenav button
        div(classes = "container") {
            id = "grinathy"
            img(src = "/images/grinathy.png", alt = "menu", classes = "pinned-top-left") {
                onClick = "openNav()"
                onMouseOver = "this.src='/images/grinathy_click.png';"
                onMouseOut = "this.src='/images/grinathy.png';"
            }
        }

        authBar(user)

        // site header
        div(classes = "panel") {
            id = "header"
            h1 { +"isaac \"newx\" turner" }
            h2 { +"portfolio Site" }
            p {}
        }

        // site content
        div {
            id = "content"

            projects.forEach { project ->
                h2 {
                    id = project.anchor
                    +project.title
                }

                div(classes = "scroll-container") {
                    attributes["data-folder"] = project.folder
                    attributes["data-frames"] = project.frameCount.toString()
                    div(classes = "canvas-sticky") {
                        canvas {}
                    }
                }

				div(classes = "panel") {
					h2 {
						id = project.anchor
						+project.title
					}
					p {
						id = "${project.anchor}-desc"
						// description is html written by the admin (trusted), so it is not escaped
						unsafe { +project.descriptionHtml }
					}
					externalLinks(project.links)
					likeButton(project, user)
				}
                br(); br()
            	}
        }

        // footer
        footer {
            br(); hr(); br()

            externalLinks(
                listOf(
                    ProjectLink("github", "https://github.com/newx-it"),
                    ProjectLink("linkedin", "https://www.linkedin.com/in/isaac-turner-newx"),
                )
            )

            br(); hr(); br()

            div {
                style = "text-align: center;"
                a(href = "#header") { +"top" }
            }

            br()
        }

        script(src = "/scroll-scrubber.js") {}
        script(src = "/sidenav.js") {}
        script(src = "/likes.js") {}
    }
}

// login, admin, auth, etc.
fun HTML.simplePage(pageTitle: String, wide: Boolean = false, content: DIV.() -> Unit) {
    lang = "en"
    head {
        meta(charset = "UTF-8")
        meta(name = "viewport", content = "width=device-width, initial-scale=1.0")
        meta(name = "referrer", content = "no-referrer") // keeps magic-link tokens out of referer headers
        meta(name = "robots", content = "noindex")
        title("newx - $pageTitle")
        link(rel = "stylesheet", href = "/styles.css")
        link(rel = "icon", type = "image/png", href = "/images/grinathy.png")
    }
    body {
        div(classes = if (wide) "panel wide" else "panel") { content() }
    }
}

fun HTML.loginPage(next: String, error: String? = null) = simplePage("sign in") {
    h2 { +"sign in" }
    p { +"enter your email and i'll send you a one-time sign-in link. no password needed." }
    if (error != null) p(classes = "error") { +error }
    form(action = "/login", method = FormMethod.post) {
        input(type = InputType.hidden, name = "next") { value = next }
        input(type = InputType.email, name = "email") {
            placeholder = "you@example.com"
            required = true
            attributes["autocomplete"] = "email"
        }
        button(type = ButtonType.submit) { +"email me a link" }
    }
    p { a(href = "/") { +"back to the site" } }
}

fun HTML.checkEmailPage(email: String) = simplePage("check your email") {
    h2 { +"check your email" }
    p { +"if $email is a valid address, a sign-in link is on its way. it works once and expires in 15 minutes." }
    p { a(href = "/") { +"back to the site" } }
}

fun HTML.verifyPage(token: String, next: String) = simplePage("confirm sign in") {
    h2 { +"almost there" }
    p { +"press the button to finish signing in." }
    form(action = "/auth/verify", method = FormMethod.post) {
        input(type = InputType.hidden, name = "token") { value = token }
        input(type = InputType.hidden, name = "next") { value = next }
        button(type = ButtonType.submit) { +"sign in" }
    }
}

fun HTML.messagePage(heading: String, message: String, href: String, linkText: String) = simplePage(heading) {
    h2 { +heading }
    p { +message }
    p { a(href = href) { +linkText } }
}
