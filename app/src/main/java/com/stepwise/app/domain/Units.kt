package com.stepwise.app.domain

object Units {
    private const val LB_PER_KG = 2.20462
    private const val M_PER_MILE = 1_609.344
    private const val ML_PER_FL_OZ = 29.5735

    fun steps(value: Int): String = "%,d".format(value)

    fun distance(meters: Double, metric: Boolean): String =
        if (metric) "%.1f km".format(meters / 1000.0) else "%.1f mi".format(meters / M_PER_MILE)

    fun weight(kg: Double, metric: Boolean): String =
        if (metric) "%.1f kg".format(kg) else "%.1f lb".format(kg * LB_PER_KG)

    fun signedWeight(kg: Double, metric: Boolean): String {
        val value = if (metric) kg else kg * LB_PER_KG
        val unit = if (metric) "kg" else "lb"
        return "%+.1f %s".format(value, unit)
    }

    /** Weekly loss pace, keeping 0.25 kg readable. */
    fun pace(kgPerWeek: Double, metric: Boolean): String =
        if (metric) {
            val text = if ((kgPerWeek * 10) % 1.0 == 0.0) "%.1f".format(kgPerWeek) else "%.2f".format(kgPerWeek)
            "$text kg a week"
        } else {
            "%.1f lb a week".format(kgPerWeek * LB_PER_KG)
        }

    fun weightUnit(metric: Boolean): String = if (metric) "kg" else "lb"

    fun toKg(value: Double, metric: Boolean): Double = if (metric) value else value / LB_PER_KG

    fun fromKg(kg: Double, metric: Boolean): Double = if (metric) kg else kg * LB_PER_KG

    fun water(ml: Int, metric: Boolean): String =
        if (metric) "%.1f L".format(ml / 1000.0) else "%.0f fl oz".format(ml / ML_PER_FL_OZ)

    fun cmToFeetInches(cm: Double): Pair<Int, Int> {
        val totalInches = (cm / 2.54).toInt()
        return (totalInches / 12) to (totalInches % 12)
    }

    fun feetInchesToCm(feet: Int, inches: Int): Double = (feet * 12 + inches) * 2.54
}
