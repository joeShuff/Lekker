package app.lekker

import app.lekker.auth.MeResponse
import app.lekker.household.HouseholdDetail
import app.lekker.household.HouseholdFeatures
import app.lekker.household.Invite
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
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
        assertEquals(me.households.single().id, me.currentHouseholdId)

        val detail = joe.getJson<HouseholdDetail>("/api/household")
        assertEquals(listOf("Joe", "Sam"), detail.members.map { it.displayName })
    }

    @Test
    fun `a removed member loses the household straight away`() = lekkerTest {
        val joe = signedIn()
        val invite = joe.postJson<Invite>("/api/household/invites")
        val sam = signedIn("sam@example.com", "Sam", inviteCode = invite.code)
        val samId = sam.getJson<MeResponse>("/api/me").id
        joe.deleteOk("/api/household/members/$samId")

        assertEquals(null, sam.getJson<MeResponse>("/api/me").currentHouseholdId)
        assertEquals(HttpStatusCode.Conflict, sam.get("/api/household").status)
        assertEquals(HttpStatusCode.Forbidden, sam.put("/api/households/current") {
            contentType(ContentType.Application.Json)
            setBody(mapOf("householdId" to joe.getJson<HouseholdDetail>("/api/household").id))
        }.status)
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
    fun `a household picks the oven scale it reads first`() = lekkerTest {
        val joe = signedIn()
        assertEquals("celsius", joe.getJson<HouseholdDetail>("/api/household").ovenScale)
        for (scale in listOf("fahrenheit", "gas", "fan")) {
            assertEquals(scale, joe.patchJson<HouseholdDetail>("/api/household", mapOf("ovenScale" to scale)).ovenScale)
        }
        assertEquals("fan", joe.getJson<MeResponse>("/api/me").households.single().ovenScale)
        assertEquals(HttpStatusCode.BadRequest, joe.patch("/api/household") { jsonBody(mapOf("ovenScale" to "kelvin")) }.status)
    }

    @Test
    fun `a household turns features off for everyone in it`() = lekkerTest {
        val joe = signedIn()
        assertEquals(HouseholdFeatures(plan = true, shopping = true, freezer = true), joe.getJson<HouseholdDetail>("/api/household").features)
        val sam = signedIn("sam@example.com", "Sam", inviteCode = joe.postJson<Invite>("/api/household/invites").code)
        joe.postJson<MeResponse>("/api/households", mapOf("name" to "Cabin"))

        sam.patchJson<HouseholdDetail>("/api/household", mapOf("features" to mapOf("freezer" to false)))
        // Only what's sent changes, so two people changing different ones don't undo each other.
        val updated = sam.patchJson<HouseholdDetail>("/api/household", mapOf("features" to mapOf("plan" to false)))
        assertEquals(HouseholdFeatures(plan = false, shopping = true, freezer = false), updated.features)
        sam.patchJson<HouseholdDetail>("/api/household", mapOf("features" to emptyMap<String, Boolean>()))
        assertEquals(
            mapOf("Cabin" to HouseholdFeatures(), "Home" to updated.features),
            joe.getJson<MeResponse>("/api/me").households.associate { it.name to it.features },
        )
        assertEquals(HttpStatusCode.OK, sam.get("/api/stock").status)
        assertEquals(HouseholdFeatures(freezer = false), sam.patchJson<HouseholdDetail>("/api/household", mapOf("features" to mapOf("plan" to true))).features)
    }
}
