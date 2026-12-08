package portfolio

// from environment variables,
// see README
data class Config(
    val port: Int,
    val baseUrl: String,
    val dbUrl: String,
    val dbUser: String,
    val dbPassword: String?,
    val adminEmails: Set<String>,
    val smtpHost: String?,
    val smtpPort: Int,
    val smtpUser: String?,
    val smtpPassword: String?,
    val smtpStartTls: Boolean,
    val smtpSsl: Boolean,
    val mailFrom: String,
) {
    val secureCookies: Boolean get() = baseUrl.startsWith("https://")

    companion object {
        fun fromEnv(): Config {
            fun env(name: String): String? = System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }
            return Config(
                port = env("PORT")?.toIntOrNull() ?: 8080,
                baseUrl = (env("BASE_URL") ?: "http://localhost:8080").trimEnd('/'),
                dbUrl = env("DATABASE_URL") ?: "jdbc:postgresql://localhost:5432/portfolio",
                dbUser = env("DB_USER") ?: "postgres",
                dbPassword = env("DB_PASSWORD"),
                adminEmails = env("ADMIN_EMAILS")
                    ?.split(',')?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }?.toSet()
                    ?: emptySet(),
                smtpHost = env("SMTP_HOST"),
                smtpPort = env("SMTP_PORT")?.toIntOrNull() ?: 587,
                smtpUser = env("SMTP_USER"),
                smtpPassword = env("SMTP_PASSWORD"),
                smtpStartTls = env("SMTP_STARTTLS")?.toBooleanStrictOrNull() ?: true,
                smtpSsl = env("SMTP_SSL")?.toBooleanStrictOrNull() ?: false,
                mailFrom = env("MAIL_FROM") ?: "portfolio <no-reply@localhost>",
            )
        }
    }
}
