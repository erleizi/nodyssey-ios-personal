package io.github.nodyssey.data.tools

import kotlinx.datetime.LocalDate

/** Bounded, local and intentionally conservative: ambiguous fields are absent, never inferred from the form defaults. */
object VpsSelectionParser {
    const val MAX_SELECTION_LENGTH = 4096

    data class Price(val amount: String, val currency: String)

    data class Candidates(val renewal: Price? = null, val cycleDays: Int? = null, val expiry: LocalDate? = null, val asking: Price? = null)

    // Match whole labelled fields, not just a number somewhere in a sentence. Bare $ and ¥ are deliberately absent.
    private val currencyAliases = mapOf(
        "美元" to "USD", "美金" to "USD", "us$" to "USD", "人民币元" to "CNY", "人民幣元" to "CNY", "人民币" to "CNY", "人民幣" to "CNY", "rmb" to "CNY", "元" to "CNY",
        "欧元" to "EUR", "歐元" to "EUR", "港元" to "HKD", "港币" to "HKD", "港幣" to "HKD", "英镑" to "GBP", "英鎊" to "GBP", "日元" to "JPY", "日圆" to "JPY", "日圓" to "JPY",
        "加元" to "CAD", "加币" to "CAD", "澳元" to "AUD", "新加坡元" to "SGD", "新台币" to "TWD", "新臺幣" to "TWD", "新台幣" to "TWD", "台币" to "TWD", "台幣" to "TWD",
    ) + VpsValueCalculator.currencies.associateBy { it.lowercase() }
    private val unit = currencyAliases.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
    private const val AMOUNT = "(?:0|[1-9][0-9]{0,8})(?:\\.[0-9]{1,6})?"
    private val moneyAfter = Regex("($AMOUNT)\\s*($unit)", RegexOption.IGNORE_CASE)
    private val moneyBefore = Regex("($unit)\\s*($AMOUNT)", RegexOption.IGNORE_CASE)

    private fun money(value: String): Price? {
        val suffix = moneyAfter.matchEntire(value)
        val match = suffix ?: moneyBefore.matchEntire(value) ?: return null
        val amount = match.groupValues[if (suffix == null) 2 else 1]
        val currency = currencyAliases[match.groupValues[if (suffix == null) 1 else 2].lowercase()] ?: return null
        return if (amount.toDouble() > 0.0) Price(amount, currency) else null
    }

    private fun label(pattern: String) = Regex("^(?:$pattern)\\s*(?:[:=]|为|為|是)?\\s*", RegexOption.IGNORE_CASE)
    private val renewalLabel = label("(?:每周期|每週期)?(?:续费|續費)(?:金额|金額|价格|價格|价|價|费用|費用)?|renewal(?:\\s+(?:price|cost|amount))?\\b")
    private val askingLabel = label("(?:交易价格|交易價格|交易价|交易價|出售价格|出售價格|出售价|出售價|转让价|轉讓價|售价|售價|出价|出價)|(?:asking(?:\\s+price)?|selling\\s+price|sale\\s+price)\\b")
    private val cycleLabel = label("(?:付款|付费|付費|计费|計費)?(?:周期|週期)(?:天数|天數)?|(?:billing\\s+cycle|cycle)\\b")
    private val expiryLabel = label("(?:到期|过期|過期)(?:日期|时间|時間|日)?|(?:expiry(?:\\s+date)?|expiration\\s+date|expires(?:\\s+on)?)\\b")
    private val sellingSuffix = Regex("(?:出(?:手|售)?|转让|轉讓)$")
    private val dayCount = Regex("([1-9][0-9]{0,4})\\s*(?:天|日|days?)", RegexOption.IGNORE_CASE)
    private val isoDay = Regex("([0-9]{4})([-./])([0-9]{1,2})[-./]([0-9]{1,2})")
    private val chineseDay = Regex("([0-9]{4})年\\s*([0-9]{1,2})月\\s*([0-9]{1,2})(?:日|号|號)")
    private val presets = mapOf(
        "月" to 30, "月付" to 30, "monthly" to 30, "month" to 30,
        "季" to 90, "季付" to 90, "季度" to 90, "quarterly" to 90,
        "半年" to 180, "半年付" to 180, "semiannual" to 180,
        "年" to 365, "年付" to 365, "一年" to 365, "一年付" to 365, "annual" to 365, "annually" to 365, "year" to 365,
        "两年" to 730, "兩年" to 730, "两年付" to 730, "兩年付" to 730, "2年" to 730, "biennial" to 730,
        "三年" to 1095, "三年付" to 1095, "三年一付" to 1095, "3年" to 1095, "triennial" to 1095,
    )

    private fun days(s: String): Int? = presets[s.lowercase()] ?: dayCount.matchEntire(s)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..36500 }

    private fun date(s: String): LocalDate? {
        val iso = isoDay.matchEntire(s)
        val (y, m, d) = if (iso != null) {
            val v = iso.groupValues
            if (s.count { it.toString() == v[2] } != 2) return null
            Triple(v[1], v[3], v[4])
        } else {
            val v = chineseDay.matchEntire(s)?.groupValues ?: return null
            Triple(v[1], v[2], v[3])
        }
        if (y.toInt() !in 1900..9999) return null
        return runCatching { LocalDate(y.toInt(), m.toInt(), d.toInt()) }.getOrNull()
    }

    /** A second conflicting or malformed explicit value invalidates only its own field. */
    private class Unique<T>(private val equivalent: (T, T) -> Boolean = { a, b -> a == b }) {
        private var value: T? = null
        private var uncertain = false
        fun offer(next: T?) {
            val first = value
            if (next == null || (first != null && !equivalent(first, next))) {
                uncertain = true
            } else if (first == null) {
                value = next
            }
        }
        fun result(): T? = if (uncertain) null else value
    }

    fun parse(text: String): Candidates {
        if (text.isEmpty() || text.length > MAX_SELECTION_LENGTH) return Candidates()
        val comparable: (Price, Price) -> Boolean = { a, b -> a.currency == b.currency && a.amount.toDouble() == b.amount.toDouble() }
        val renewal = Unique(comparable)
        val asking = Unique(comparable)
        val period = Unique<Int>()
        val expiry = Unique<LocalDate>()

        fun renewalTerm(raw: String, labelled: Boolean) {
            val split = raw.indexOfFirst { it == '/' || it == '·' }
            if (split < 0) {
                if (labelled) renewal.offer(money(raw))
                return
            }
            val price = money(raw.substring(0, split).trim())
            val term = days(raw.substring(split + 1).trim())
            if (labelled || (price != null && term != null)) {
                renewal.offer(price.takeIf { term != null })
                period.offer(term)
            }
        }

        fun clause(raw: String) {
            val s = raw.trim().removePrefix("- ").trim().trim('*').trim()
            if (s.isEmpty()) return
            fun tail(pattern: Regex): String? = pattern.find(s)?.let { s.substring(it.range.last + 1).trim() }
            val r = tail(renewalLabel)
            if (r != null) {
                renewalTerm(r, true)
                return
            }
            val a = tail(askingLabel)
            if (a != null) {
                asking.offer(money(a))
                return
            }
            val d = tail(expiryLabel)
            if (d != null) {
                expiry.offer(date(d))
                return
            }
            val p = tail(cycleLabel)
            if (p != null) {
                period.offer(days(p))
                return
            }
            val sale = sellingSuffix.find(s)
            if (sale != null) {
                asking.offer(money(s.substring(0, sale.range.first).trim().removePrefix("想按").trim()))
                return
            }
            // An unlabelled amount is a renewal only when an explicit currency AND a billing period bind it.
            if ('/' in s || '·' in s) renewalTerm(s, false) else presets[s.lowercase()]?.let(period::offer)
        }

        val normalized = buildString(text.length) {
            text.forEach { ch ->
                append(
                    when {
                        ch.code in 0xFF01..0xFF5E -> (ch.code - 0xFEE0).toChar()
                        ch == '\u3000' || ch == '\u00A0' -> ' '
                        else -> ch
                    },
                )
            }
        }
        normalized.lineSequence().forEach { line ->
            if ('|' in line) {
                // A two-column table is a labelled pair, not two unrelated free-text snippets.
                val cells = line.trim().trim('|').split('|')
                if (cells.size == 2) clause(cells[0].trim().trim('*') + ":" + cells[1].trim().trim('*'))
            } else {
                var from = 0
                for (i in line.indices) {
                    if (line[i] !in ",;。") continue
                    if (line[i] == ',' && i > from && i + 1 < line.length && line[i - 1].isDigit() && line[i + 1].isDigit()) {
                        // Don't turn 1,500 USD into 500 USD. A completed labelled date before the comma isn't a grouped amount.
                        // A valid date prefix is short; avoid rescanning a long list of comma-separated digits.
                        if (i - from > 64) continue
                        val left = line.substring(from, i).trim()
                        val marker = expiryLabel.find(left)
                        if (marker == null || date(left.substring(marker.range.last + 1).trim()) == null) continue
                    }
                    clause(line.substring(from, i))
                    from = i + 1
                }
                clause(line.substring(from))
            }
        }
        return Candidates(renewal.result(), period.result(), expiry.result(), asking.result())
    }
}
