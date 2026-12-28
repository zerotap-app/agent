package com.inscode.zerotap.agent.tools.capabilities

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.inscode.zerotap.agent.tools.CompanionTool
import com.inscode.zerotap.agent.tools.CompanionToolRegistry
import com.inscode.zerotap.agent.tools.CompanionToolResult
import com.inscode.zerotap.agent.tools.ToolPreferences
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import timber.log.Timber

/**
 * Registers the "contacts_search" tool when READ_CONTACTS permission is granted.
 */
object ContactsCapability {

    private const val TOOL_NAME = "contacts_search"
    private const val MAX_RESULTS = 20

    fun allTools(context: Context): List<CompanionTool> = listOf(
        CompanionTool(
            name = TOOL_NAME,
            description = "Search device contacts by name or phone number",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("query") {
                        put("type", "string")
                        put("description", "Search term (name, phone number, or email)")
                    }
                }
                putJsonArray("required") { add(JsonPrimitive("query")) }
            },
            category = "personal_data",
            execute = { args -> searchContacts(context, args) },
        )
    )

    fun registerEnabled(context: Context, registry: CompanionToolRegistry, toolPreferences: ToolPreferences) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        allTools(context).filter { toolPreferences.isToolEnabled(it.name) }.forEach { registry.register(it) }
    }

    fun unregister(registry: CompanionToolRegistry) {
        registry.unregister(TOOL_NAME)
    }

    private fun searchContacts(context: Context, args: JsonObject): CompanionToolResult {
        val query = args["query"]?.jsonPrimitive?.content
            ?: return CompanionToolResult(success = false, error = "Missing required parameter: query")
        return try {
            val contacts = queryContacts(context, query)
            val json = buildJsonArray {
                for (contact in contacts) {
                    add(buildJsonObject {
                        put("name", contact.name)
                        putJsonArray("phones") { contact.phones.forEach { add(JsonPrimitive(it)) } }
                        putJsonArray("emails") { contact.emails.forEach { add(JsonPrimitive(it)) } }
                    })
                }
            }
            CompanionToolResult(success = true, result = json.toString())
        } catch (e: Exception) {
            Timber.e(e, "Contacts search failed")
            CompanionToolResult(success = false, error = "Contacts search failed: ${e.message}")
        }
    }

    private data class ContactEntry(
        val id: String,
        val name: String,
        val phones: List<String>,
        val emails: List<String>,
    )

    private fun queryContacts(context: Context, query: String): List<ContactEntry> {
        val resolver = context.contentResolver
        val contactIds = mutableListOf<Pair<String, String>>() // id to name
        resolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} LIKE ?",
            arrayOf("%$query%"),
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} ASC",
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
            val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
            while (cursor.moveToNext() && contactIds.size < MAX_RESULTS) {
                val id = cursor.getString(idIdx) ?: continue
                val name = cursor.getString(nameIdx) ?: continue
                contactIds.add(id to name)
            }
        }
        return contactIds.map { (id, name) ->
            ContactEntry(
                id = id,
                name = name,
                phones = getPhonesForContact(resolver, id),
                emails = getEmailsForContact(resolver, id),
            )
        }
    }

    private fun getPhonesForContact(
        resolver: android.content.ContentResolver,
        contactId: String,
    ): List<String> {
        val phones = mutableListOf<String>()
        resolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(contactId),
            null,
        )?.use { cursor ->
            val idx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                cursor.getString(idx)?.let { phones.add(it) }
            }
        }
        return phones.distinct()
    }

    private fun getEmailsForContact(
        resolver: android.content.ContentResolver,
        contactId: String,
    ): List<String> {
        val emails = mutableListOf<String>()
        resolver.query(
            ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS),
            "${ContactsContract.CommonDataKinds.Email.CONTACT_ID} = ?",
            arrayOf(contactId),
            null,
        )?.use { cursor ->
            val idx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
            while (cursor.moveToNext()) {
                cursor.getString(idx)?.let { emails.add(it) }
            }
        }
        return emails.distinct()
    }
}
