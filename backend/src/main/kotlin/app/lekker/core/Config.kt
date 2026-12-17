package app.lekker.core

data class AppConfig(
    val port: Int,
    val databaseUrl: String,
    val databaseUser: String,
    val databasePassword: String,
    /** Where uploaded photos are kept. Mount a volume here in Docker. */
    val dataDir: String,
    /** Set the Secure flag on the session cookie. Turn off only for plain-http local use. */
    val secureCookies: Boolean,
    /** Allow sign-ups without an invite code. The very first user can always sign up. */
    val openRegistration: Boolean,
) {
    companion object {
        fun fromEnv(env: Map<String, String> = System.getenv()): AppConfig = AppConfig(
            port = env["PORT"]?.toIntOrNull() ?: 8080,
            databaseUrl = env["DATABASE_URL"] ?: "jdbc:postgresql://localhost:5432/lekker",
            databaseUser = env["DATABASE_USER"] ?: "lekker",
            databasePassword = env["DATABASE_PASSWORD"] ?: "lekker",
            dataDir = env["LEKKER_DATA_DIR"] ?: "./data",
            secureCookies = env["LEKKER_SECURE_COOKIES"]?.toBooleanStrictOrNull() ?: false,
            openRegistration = env["LEKKER_OPEN_REGISTRATION"]?.toBooleanStrictOrNull() ?: false,
        )
    }
}
