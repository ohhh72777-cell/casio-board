package com.tarek.casioboard.engine.calc

import com.tarek.casioboard.engine.math.Num
import com.tarek.casioboard.engine.math.Rational
import java.math.BigInteger

/** Stores a value as text without losing exactness: Q|2|3 = 2/3, S|1|2|3 = √3/2, P|2|3 = 2π/3, D|0.123 = a decimal. */
object NumCodec {
    fun encode(n: Num): String = when (n) {
        is Num.Exact -> "Q|${n.q.num}|${n.q.den}"
        is Num.Surd -> "S|${n.coef.num}|${n.coef.den}|${n.rad}"
        is Num.PiQ -> "P|${n.q.num}|${n.q.den}"
        is Num.Approx -> "D|${n.d}"
    }

    fun decode(s: String): Num? = runCatching {
        val p = s.split("|")
        when (p[0]) {
            "Q" -> Num.Exact(Rational.of(BigInteger(p[1]), BigInteger(p[2])))
            "S" -> Num.Surd(Rational.of(BigInteger(p[1]), BigInteger(p[2])), BigInteger(p[3]))
            "P" -> Num.PiQ(Rational.of(BigInteger(p[1]), BigInteger(p[2])))
            "D" -> Num.Approx(p[1].toDouble())
            else -> null
        }
    }.getOrNull()
}
