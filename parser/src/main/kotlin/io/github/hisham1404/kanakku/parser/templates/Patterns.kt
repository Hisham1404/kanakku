package io.github.hisham1404.kanakku.parser.templates

import io.github.hisham1404.kanakku.parser.Amounts
import io.github.hisham1404.kanakku.parser.SmsDates

/** Regex pieces shared by all templates, so each template reads close to the SMS it matches. */
internal object P {
    /** A currency marker and an amount: "Rs 1,240.00", "Rs.99", "INR 5,000", "₹ 250". */
    fun money(group: String = "amount") = """(?:Rs\.?|INR|₹)\s?(?<$group>${Amounts.NUMBER})"""

    /** An amount with no currency marker, as in SBI's "debited by 250.0". */
    fun bare(group: String = "amount") = """(?<$group>${Amounts.NUMBER})"""

    /** A date in any format banks use. */
    fun date(group: String = "date") = """(?<$group>${SmsDates.DATE})"""

    /** A time such as 14:05, 14:05:12 or 9:41 AM. */
    fun time(group: String = "time") = """(?<$group>${SmsDates.TIME})"""

    /** Masked digits such as XX512, XXX512, X1234, xx9876 or **1234. Captures only the digits. */
    fun masked(group: String = "digits") = """[X*]+(?<$group>\d{3,6})"""

    /** A UPI ID such as name@okexample. */
    fun vpa(group: String = "vpa") = """(?<$group>[a-z0-9][a-z0-9._-]*@[a-z][a-z0-9]+)"""
}
