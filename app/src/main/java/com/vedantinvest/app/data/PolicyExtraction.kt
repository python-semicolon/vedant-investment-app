package com.vedantinvest.app.data

import android.content.Context
import com.vedantinvest.app.domain.iso
import com.vedantinvest.app.domain.parseDay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * AI auto-fill of a policy from its PDF, through the same n8n workflow the website uses
 * (src/config aiConfig WEBHOOK_URL). The PDF is posted as multipart form data and the
 * workflow answers with the fields it found, under any of several names.
 */
object PolicyExtraction {
    private const val WEBHOOK_URL = "https://n8n.srv954870.hstgr.cloud/webhook/e143d432-be0e-4631-a5ab-7172f0221f6f"
    const val MAX_PDF_BYTES = 10L * 1024 * 1024

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    /** Form field -> the names the AI may use for it, as on the website */
    private val FIELD_KEYS: Map<String, List<String>> = mapOf(
        "policyholderName" to listOf("policyholderName", "policyholder_name", "name", "customer_name", "insured_name", "client_name", "policy_holder", "holder_name", "customer", "insured", "POLICY HOLDER NAME", "INSURED NAME", "CUSTOMER NAME"),
        "policyNumber" to listOf("policyNumber", "policy_number", "policyNo", "policy_no", "policy_id", "contract_number", "certificate_number", "document_number", "uin_no", "uinNo", "Policy No", "POLICY NUMBER", "Certificate No"),
        "insuranceCompany" to listOf("insuranceCompany", "insurance_company", "company", "insurer", "company_name", "provider", "insurance_provider", "underwriter", "issuer", "INSURANCE COMPANY", "INSURER"),
        "startDate" to listOf("startDate", "start_date", "fromDate", "from_date", "effectiveDate", "effective_date", "policy_start", "inception_date", "commencement_date", "valid_from", "From", "FROM DATE", "POLICY START DATE"),
        "expiryDate" to listOf("expiryDate", "expiry_date", "toDate", "to_date", "maturityDate", "maturity_date", "policy_end", "expiration_date", "valid_till", "end_date", "renewal_date", "To", "TO DATE", "EXPIRY DATE", "POLICY END DATE"),
        "totalPremium" to listOf("totalPremium", "total_premium", "final_premium", "payable_premium", "grand_total", "amount_payable", "total_amount", "net_payable", "finalAmount", "payableAmount", "premiumAmount", "premium_amount", "premium", "gross_premium", "TOTAL PREMIUM", "FINAL AMOUNT"),
        "netPremium" to listOf("netPremium", "net_premium", "basicPremium", "basic_premium", "base_premium", "premium_before_tax", "core_premium", "corePremium", "Net Premium", "BASE PREMIUM"),
        "gst" to listOf("gst", "tax", "gst_amount", "tax_amount", "service_tax", "serviceTax", "igst", "total_tax", "GST", "TAX AMOUNT"),
        "contactNo" to listOf("contactNo", "contact_no", "phone", "mobile", "mobile_no", "phone_number", "contact_number", "telephone", "Mobile", "MOBILE NO"),
        "emailId" to listOf("emailId", "email_id", "email", "email_address", "contact_email", "Email", "EMAIL ID"),
        "registrationNo" to listOf("registrationNo", "registration_no", "regNo", "vehicleNumber", "vehicle_no", "reg_no", "vehicle_number", "registration_number", "vehicle_registration", "REG NO", "VEHICLE NUMBER"),
        "engineNo" to listOf("engineNo", "engine_no", "engineNumber", "engine_number", "Engine No", "ENGINE NUMBER"),
        "chasisNo" to listOf("chasisNo", "chassisNo", "chasis_no", "chassis_no", "chassis_number", "vin", "frame_number", "Chassis No", "CHASSIS NUMBER", "VIN"),
        "hp" to listOf("hp", "horsepower", "engine_power", "power", "bhp", "cc", "cubic_capacity", "HP", "BHP"),
        "idv" to listOf("idv", "insured_declared_value", "vehicleValue", "vehicle_value", "declared_value", "sumInsured", "sum_insured", "IDV", "SUM INSURED"),
        "ncbPercentage" to listOf("ncbPercentage", "ncb_percentage", "ncb", "noClaimBonus", "no_claim_bonus", "bonus_percentage", "NCB"),
        "riskLocationAddress" to listOf("riskLocationAddress", "risk_location_address", "address", "location", "registered_address", "risk_address", "garaging_address", "RISK LOCATION", "REGISTERED ADDRESS"),
        "referenceFromName" to listOf("referenceFromName", "reference_from_name", "agent_name", "broker_name", "intermediary", "advisor_name"),
    )
    private val PRODUCT_KEYS = listOf("productType", "product_type", "type", "policy_type", "coverage_type", "insurance_type", "plan_type", "category", "line_of_business", "Product Type")
    private val NESTED = listOf("policyDetails", "vehicleDetails", "premiumDetails", "customerDetails", "clientDetails")
    private val AMOUNT_FIELDS = setOf("totalPremium", "netPremium", "gst", "idv")
    private val EXTRA_DATE_FORMATS = listOf("dd-MMM-yyyy", "d-MMM-yyyy", "dd.MM.yyyy", "dd/MM/yy", "d MMMM yyyy", "MMM d, yyyy")
        .map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) }

    /** Reads the PDF and returns the policy form fields the AI found (only non-blank ones) */
    suspend fun extract(context: Context, file: PickedFile): Map<String, String> = withContext(Dispatchers.IO) {
        if (file.size > MAX_PDF_BYTES) throw IllegalStateException("The PDF is too large for AI auto-fill (10 MB at most).")
        val bytes = context.contentResolver.openInputStream(file.uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Couldn't read ${file.name}")
        if (bytes.size > MAX_PDF_BYTES) throw IllegalStateException("The PDF is too large for AI auto-fill (10 MB at most).")

        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("pdf", file.name, bytes.toRequestBody("application/pdf".toMediaTypeOrNull()))
            .addFormDataPart("fileName", file.name)
            .addFormDataPart("fileSize", bytes.size.toString())
            .addFormDataPart("timestamp", java.time.Instant.now().toString())
            .build()
        val request = Request.Builder().url(WEBHOOK_URL).post(body).build()
        val text = try {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw IllegalStateException("AI auto-fill failed (error ${response.code}). Please fill the form manually.")
                raw
            }
        } catch (_: IOException) {
            throw IllegalStateException("AI auto-fill couldn't be reached. Check your connection and try again.")
        }
        if (text.isBlank()) throw IllegalStateException("The AI returned nothing for this PDF. Please fill the form manually.")
        val data = unwrap(text) ?: throw IllegalStateException("The AI's answer couldn't be read. Please fill the form manually.")
        mapFields(data)
    }

    /** The workflow answers [{output:{...}}], {output:{...}}, {data:{...}} or the fields directly */
    private fun unwrap(text: String): JSONObject? {
        val root: Any = runCatching { JSONObject(text) }.getOrNull() ?: runCatching { JSONArray(text) }.getOrNull() ?: return null
        val first = if (root is JSONArray) (if (root.length() > 0) root.opt(0) else null) else root
        val obj = first as? JSONObject ?: return null
        val inner = obj.opt("output") ?: obj.opt("data")
        return when (inner) {
            is JSONObject -> inner
            // Some workflows send the model's JSON as a string, sometimes inside a code fence
            is String -> runCatching { JSONObject(inner.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()) }.getOrNull()
            else -> obj
        }
    }

    private fun mapFields(data: JSONObject): Map<String, String> {
        // Top-level fields first; nested sections (policyDetails, vehicleDetails...) fill the gaps
        val sources = listOf(data) + NESTED.mapNotNull { data.optJSONObject(it) }
        fun find(keys: List<String>): String {
            for (source in sources) {
                for (key in keys) {
                    val value = source.valueOf(key) ?: continue
                    if (value.isNotBlank()) return value
                }
            }
            return ""
        }

        val result = mutableMapOf<String, String>()
        FIELD_KEYS.forEach { (field, keys) ->
            val raw = find(keys)
            val value = when (field) {
                "startDate", "expiryDate" -> toIsoDate(raw)
                in AMOUNT_FIELDS -> cleanAmount(raw)
                "ncbPercentage" -> raw.filter { it.isDigit() || it == '.' }
                "registrationNo" -> raw.uppercase()
                else -> raw
            }
            if (value.isNotBlank()) result[field] = value
        }
        find(PRODUCT_KEYS).takeIf { it.isNotBlank() }?.let { result["productType"] = productTypeFor(it) }
        return result
    }

    private fun JSONObject.valueOf(key: String): String? {
        val actual = if (has(key)) key else keys().asSequence().firstOrNull { it.equals(key, ignoreCase = true) } ?: return null
        if (isNull(actual)) return null
        return when (val value = opt(actual)) {
            is String -> value.trim()
            is Number, is Boolean -> value.toString()
            else -> null
        }
    }

    /** "₹ 12,345.00" -> "12345.00" */
    private fun cleanAmount(raw: String): String {
        val cleaned = raw.replace(",", "").replace(Regex("""(?i)rs\.?|inr|₹"""), "").trim()
        return Regex("""\d+(\.\d+)?""").find(cleaned)?.value.orEmpty()
    }

    /** A date in any common format as yyyy-MM-dd, the way policies store dates; blank if unreadable */
    private fun toIsoDate(raw: String): String {
        if (raw.isBlank()) return ""
        val candidates = listOf(raw.trim(), raw.trim().substringBefore('T'), raw.trim().substringBefore(' '))
        for (candidate in candidates) {
            parseDay(candidate)?.let { return it.iso() }
            for (format in EXTRA_DATE_FORMATS) {
                runCatching { return LocalDate.parse(candidate, format).iso() }
            }
        }
        return ""
    }

    /** The website's product type rules (Lt in the policy form) */
    fun productTypeFor(raw: String): String {
        val t = raw.uppercase().trim()
        return when {
            listOf("TWO", "2W", "BIKE", "MOTORCYCLE").any { it in t } -> "TW"
            listOf("FOUR", "4W", "CAR", "PRIVATE").any { it in t } -> "FOUR WHEELER"
            listOf("COMMERCIAL", "GOODS", "TRUCK").any { it in t } -> "GCV"
            listOf("PASSENGER", "BUS", "TAXI").any { it in t } -> "PCV"
            listOf("HEALTH", "MEDICAL", "MEDICLAIM").any { it in t } -> "HEALTH"
            listOf("FIRE", "PROPERTY").any { it in t } -> "FIRE"
            listOf("LIABILITY", "PUBLIC").any { it in t } -> "LIABILITY"
            listOf("MARINE", "CARGO", "TRANSIT").any { it in t } -> "MARINE"
            listOf("LIFE", "TERM", "ENDOWMENT").any { it in t } -> "LIFE"
            else -> raw.trim().ifBlank { "MISC" }
        }
    }
}
