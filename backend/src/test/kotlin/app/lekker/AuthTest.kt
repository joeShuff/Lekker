package app.lekker

import app.lekker.auth.MeResponse
import app.lekker.household.HouseholdDetail
import app.lekker.household.Invite
import app.lekker.household.JoinedHousehold
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlin.test.Test
import kotlin.test.assertEquals

class AuthTest {
    @Test
    fun `first user can sign up, later users need an invite`() = lekkerTest {
        val joe = signedIn()
        val me = joe.getJson<MeResponse>("/api/me")
        assertEquals("Joe", me.displayName)
        assertEquals(1, me.households.size)
        assertEquals("owner", me.households.single().role)

        val stranger = newClient()
        val res = stranger.post("/api/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("email" to "x@example.com", "password" to "password123", "displayName" to "X"))
        }
        assertEquals(HttpStatusCode.Forbidden, res.status)
    }

    @Test
    fun `invite code joins the household`() = lekkerTest {
        val joe = signedIn()
        val invite = joe.postJson<Invite>("/api/household/invites")
        val partner = signedIn("sam@example.com", "Sam", inviteCode = invite.code)
        val me = partner.getJson<MeResponse>("/api/me")
        assertEquals(joe.getJson<HouseholdDetail>("/api/household").id, me.households.single().id)

        val detail = joe.getJson<HouseholdDetail>("/api/household")
        assertEquals(listOf("Joe", "Sam"), detail.members.map { it.displayName })
    }

    @Test
    fun `login and logout`() = lekkerTest {
        signedIn()
        val c = newClient()
        assertEquals(HttpStatusCode.Unauthorized, c.get("/api/me").status)
        val wrong = c.post("/api/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("email" to "joe@example.com", "password" to "nope-nope"))
        }
        assertEquals(HttpStatusCode.Unauthorized, wrong.status)
        c.postJson<MeResponse>("/api/auth/login", mapOf("email" to "JOE@example.com", "password" to "password123"))
        assertEquals(HttpStatusCode.OK, c.get("/api/me").status)
        c.post("/api/auth/logout")
        assertEquals(HttpStatusCode.Unauthorized, c.get("/api/me").status)
    }

    @Test
    fun `household settings update`() = lekkerTest {
        val joe = signedIn()
        val updated = joe.patchJson<HouseholdDetail>("/api/household", mapOf("name" to "Shuff HQ", "unitSystem" to "imperial"))
        assertEquals("Shuff HQ", updated.name)
        assertEquals("imperial", updated.unitSystem)
    }

    @Test
    fun `each request names its household`() = lekkerTest {
        val joe = signedIn()
        val home = joe.getJson<HouseholdDetail>("/api/household")
        val allotment = joe.postJson<JoinedHousehold>("/api/households", mapOf("name" to "Allotment"))
        assertEquals(listOf("Allotment", "Home"), allotment.me.households.map { it.name })

        joe.useHousehold(allotment.householdId)
        assertEquals("Allotment", joe.getJson<HouseholdDetail>("/api/household").name)
        joe.useHousehold(home.id)
        assertEquals("Home", joe.getJson<HouseholdDetail>("/api/household").name)

        val sam = signedIn("sam@example.com", "Sam", household = null, inviteCode = joe.postJson<Invite>("/api/household/invites").code)
        sam.useHousehold(allotment.householdId)
        assertEquals(HttpStatusCode.Forbidden, sam.get("/api/household").status)

        val noHeader = newClient()
        noHeader.postJson<MeResponse>("/api/auth/login", mapOf("email" to "joe@example.com", "password" to "password123"))
        assertEquals(HttpStatusCode.BadRequest, noHeader.get("/api/household").status)
    }
}
