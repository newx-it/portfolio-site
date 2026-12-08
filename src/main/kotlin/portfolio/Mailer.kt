package portfolio

import jakarta.mail.Authenticator
import jakarta.mail.Message
import jakarta.mail.PasswordAuthentication
import jakarta.mail.Session
import jakarta.mail.Transport
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.util.Properties

// mailer class
class Mailer(private val config: Config) {
    private val log = LoggerFactory.getLogger("portfolio.mail")

	// boring config stuff, from .env mostly
	    private val session: Session? = config.smtpHost?.let { host ->
        val props = Properties().apply {
            put("mail.smtp.host", host)
            put("mail.smtp.port", config.smtpPort.toString())
            put("mail.smtp.auth", (config.smtpUser != null).toString())
            put("mail.smtp.starttls.enable", config.smtpStartTls.toString())
            put("mail.smtp.ssl.enable", config.smtpSsl.toString())
            put("mail.smtp.connectiontimeout", "10000")
            put("mail.smtp.timeout", "10000")
            put("mail.smtp.writetimeout", "10000")
        }
        val auth = config.smtpUser?.let { user ->
            object : Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication =
                    PasswordAuthentication(user, config.smtpPassword.orEmpty())
            }
        }
        Session.getInstance(props, auth)
    }

	// fun part, sends the magic link
    suspend fun sendMagicLink(to: String, link: String) {
        val s = session
        if (s == null) {
            // if no smtp configured, just print
            log.info("SMTP_HOST not set. magic link for {}: {}", to, link)
            return
        }
        withContext(Dispatchers.IO) {
            val msg = MimeMessage(s)
            msg.setFrom(InternetAddress(config.mailFrom))
            msg.setRecipients(Message.RecipientType.TO, InternetAddress.parse(to))
            msg.setSubject("your sign-in link", "UTF-8")
            msg.setText(
                "Use this link to sign in:\n\n$link\n\n" +
                    "It works once and expires in 15 minutes. " +
                    "If you didn't ask for it, you can ignore this email.\n",
                "UTF-8",
            )
            Transport.send(msg)
        }
    }
}
