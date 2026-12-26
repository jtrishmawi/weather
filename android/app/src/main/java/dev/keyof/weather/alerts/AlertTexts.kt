package dev.keyof.weather.alerts

data class AlertText(val title: String, val body: String)

/** Notification texts, in the language chosen in the app. */
object AlertTexts {

    fun channel(lang: String): String =
        when (lang) {
            "fr" -> "Alertes météo"
            "ar" -> "تنبيهات الطقس"
            else -> "Weather alerts"
        }

    fun of(alert: WeatherAlert, city: String, lang: String, clock: (Long) -> String): AlertText =
        when (alert) {
            is WeatherAlert.Rain -> rain(alert, city, lang, clock(alert.at))
            is WeatherAlert.Clearing -> clearing(alert, city, lang, clock(alert.at))
        }

    private fun rain(alert: WeatherAlert.Rain, city: String, lang: String, time: String): AlertText {
        val chance = alert.probability?.takeIf { it > 0 }
        return when (lang) {
            "fr" ->
                AlertText(
                    if (alert.snow) "La neige arrive" else "La pluie arrive",
                    "Vers $time à $city" + (chance?.let { " ($it % de risque)" } ?: ""),
                )
            "ar" ->
                AlertText(
                    if (alert.snow) "ثلوج في الطريق" else "مطر في الطريق",
                    "حوالي $time في $city" + (chance?.let { " (احتمال $it%)" } ?: ""),
                )
            else ->
                AlertText(
                    if (alert.snow) "Snow on the way" else "Rain on the way",
                    "Around $time in $city" + (chance?.let { " ($it% chance)" } ?: ""),
                )
        }
    }

    private fun clearing(
        alert: WeatherAlert.Clearing,
        city: String,
        lang: String,
        time: String,
    ): AlertText =
        when (lang) {
            "fr" ->
                AlertText(
                    if (alert.snow) "La neige va s'arrêter" else "La pluie va s'arrêter",
                    "Vers $time à $city",
                )
            "ar" ->
                AlertText(
                    if (alert.snow) "ستتوقف الثلوج قريبًا" else "سيتوقف المطر قريبًا",
                    "حوالي $time في $city",
                )
            else ->
                AlertText(
                    if (alert.snow) "The snow is about to stop" else "The rain is about to stop",
                    "Around $time in $city",
                )
        }
}
