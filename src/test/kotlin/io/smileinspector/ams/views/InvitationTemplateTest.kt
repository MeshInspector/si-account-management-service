package io.smileinspector.ams.views

import com.github.jknack.handlebars.Handlebars
import com.github.jknack.handlebars.io.ClassPathTemplateLoader
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

class InvitationTemplateTest : StringSpec() {

    private val handlebars = Handlebars(ClassPathTemplateLoader("/views", ".hbs"))

    private val link = "https://portal.dev.example.com/?accountUid=acc&accountName=Acme&email=a%40b.c"

    private fun render(template: String, params: Map<String, String>): String =
        handlebars.compile(template).apply(params)

    init {
        "html template renders a single accept button" {
            val html = render(
                "invitation-template-html",
                mapOf(
                    "organizationName" to "Acme",
                    "linkTtlInHours" to "168",
                    "invitationLink" to link,
                )
            )

            html shouldContain "Accept Invitation"
            html shouldContain "https://portal.dev.example.com/?accountUid"
            html shouldNotContain "Accept Invitation (New)"
        }

        "text template carries the link unescaped" {
            val text = render(
                "invitation-template-text",
                mapOf(
                    "organizationName" to "Acme",
                    "invitationLink" to link,
                )
            )

            text shouldContain link
            text shouldNotContain "&amp;"
            text shouldNotContain "&#x3D;"
        }

        "templates warn a registered user about losing data" {
            val params = mapOf(
                "organizationName" to "Acme",
                "linkTtlInHours" to "168",
                "invitationLink" to link,
                "registeredUser" to "true",
            )

            render("invitation-template-html", params) shouldContain "you will lose access to all your current cases"
            render("invitation-template-text", params) shouldContain "you will lose access to all your current cases"
        }

        "templates do not warn a new user" {
            val params = mapOf(
                "organizationName" to "Acme",
                "linkTtlInHours" to "168",
                "invitationLink" to link,
            )

            render("invitation-template-html", params) shouldNotContain "lose access"
            render("invitation-template-text", params) shouldNotContain "lose access"
        }
    }
}
