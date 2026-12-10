package com.galaxyisland.overlay.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Per-app styling so each app feels like itself on the island: its colours, button shape and
 * text colour. Only colours and shapes — logos are never redrawn; the app's real icon comes from
 * the phone.
 */
data class AppTheme(
    val accent: Color,
    val onAccent: Color = Color.White,
    /** Button corner radius: small = squarer (Discord, Teams), large = pill (WhatsApp, Spotify). */
    val corner: Dp = 18.dp,
    /** Optional gradient for buttons and the backdrop wash (Instagram, Messenger). */
    val gradient: List<Color>? = null,
) {
    fun buttonBrush(): Brush = gradient?.let { Brush.horizontalGradient(it) } ?: Brush.horizontalGradient(listOf(accent, accent))
}

object AppThemes {
    private val ig = listOf(Color(0xFFFEDA75), Color(0xFFFA7E1E), Color(0xFFD62976), Color(0xFF962FBF), Color(0xFF4F5BD5))
    private val messenger = listOf(Color(0xFF0099FF), Color(0xFFA033FF), Color(0xFFFF5280))

    private val themes: Map<String, AppTheme> = mapOf(
        // chat & calls
        "com.discord" to AppTheme(Color(0xFF5865F2), corner = 8.dp),
        "com.whatsapp" to AppTheme(Color(0xFF25D366), Color(0xFF0B141A), corner = 22.dp),
        "com.whatsapp.w4b" to AppTheme(Color(0xFF25D366), Color(0xFF0B141A), corner = 22.dp),
        "org.telegram.messenger" to AppTheme(Color(0xFF2AABEE), corner = 12.dp),
        "com.facebook.orca" to AppTheme(Color(0xFFA033FF), corner = 22.dp, gradient = messenger),
        "com.instagram.android" to AppTheme(Color(0xFFD62976), corner = 10.dp, gradient = ig),
        "com.instagram.barcelona" to AppTheme(Color(0xFFFFFFFF), Color.Black, corner = 22.dp),
        "org.thoughtcrime.securesms" to AppTheme(Color(0xFF3A76F0), corner = 22.dp),
        "com.viber.voip" to AppTheme(Color(0xFF7360F2), corner = 22.dp),
        "com.snapchat.android" to AppTheme(Color(0xFFFFFC00), Color.Black, corner = 22.dp),
        "com.microsoft.teams" to AppTheme(Color(0xFF6264A7), corner = 4.dp),
        "us.zoom.videomeetings" to AppTheme(Color(0xFF0B5CFF), corner = 10.dp),
        "com.google.android.apps.meetings" to AppTheme(Color(0xFF00AC47), corner = 22.dp),
        "com.google.android.apps.tachyon" to AppTheme(Color(0xFF1A73E8), corner = 22.dp),
        "com.Slack" to AppTheme(Color(0xFF611F69), corner = 8.dp),
        "com.skype.raider" to AppTheme(Color(0xFF00AFF0), corner = 22.dp),
        "com.google.android.gm" to AppTheme(Color(0xFFEA4335), corner = 22.dp),
        "com.samsung.android.messaging" to AppTheme(Color(0xFF3E91FF), corner = 22.dp),
        "com.google.android.apps.messaging" to AppTheme(Color(0xFF1A73E8), corner = 22.dp),
        // media
        "com.spotify.music" to AppTheme(Color(0xFF1DB954), Color.Black, corner = 24.dp),
        "com.google.android.youtube" to AppTheme(Color(0xFFFF0033), corner = 18.dp),
        "com.google.android.apps.youtube.music" to AppTheme(Color(0xFFFF0033), corner = 24.dp),
        "com.netflix.mediaclient" to AppTheme(Color(0xFFE50914), corner = 4.dp),
        "tv.twitch.android.app" to AppTheme(Color(0xFF9146FF), corner = 6.dp),
        "com.zhiliaoapp.musically" to AppTheme(Color(0xFFFE2C55), corner = 6.dp, gradient = listOf(Color(0xFF25F4EE), Color(0xFFFE2C55))),
        "com.sec.android.app.music" to AppTheme(Color(0xFF7A5CFA), corner = 22.dp),
        "com.apple.android.music" to AppTheme(Color(0xFFFA2D48), corner = 22.dp),
        "deezer.android.app" to AppTheme(Color(0xFFA238FF), corner = 22.dp),
        // maps, rides, delivery
        "com.google.android.apps.maps" to AppTheme(Color(0xFF1A73E8), corner = 22.dp),
        "com.waze" to AppTheme(Color(0xFF33CCFF), Color.Black, corner = 22.dp),
        "ee.mtakso.client" to AppTheme(Color(0xFF32BB78), Color.Black, corner = 10.dp),
        "com.ubercab" to AppTheme(Color.White, Color.Black, corner = 6.dp),
        "com.ubercab.eats" to AppTheme(Color(0xFF06C167), Color.Black, corner = 6.dp),
        "com.wolt.android" to AppTheme(Color(0xFF009DE0), corner = 22.dp),
        "com.glovo" to AppTheme(Color(0xFFFFC244), Color.Black, corner = 22.dp),
        "com.global.foodpanda.android" to AppTheme(Color(0xFFD70F64), corner = 22.dp),
        "com.strava" to AppTheme(Color(0xFFFC4C02), corner = 6.dp),
        "com.sec.android.app.shealth" to AppTheme(Color(0xFF00B4A6), corner = 22.dp),
        // more chat & social
        "jp.naver.line.android" to AppTheme(Color(0xFF06C755), corner = 22.dp),
        "com.kakao.talk" to AppTheme(Color(0xFFFEE500), Color.Black, corner = 12.dp),
        "com.facebook.katana" to AppTheme(Color(0xFF0866FF), corner = 8.dp),
        "com.twitter.android" to AppTheme(Color.White, Color.Black, corner = 22.dp),
        "com.reddit.frontpage" to AppTheme(Color(0xFFFF4500), corner = 22.dp),
        "com.linkedin.android" to AppTheme(Color(0xFF0A66C2), corner = 22.dp),
        "com.pinterest" to AppTheme(Color(0xFFE60023), corner = 22.dp),
        "com.tinder" to AppTheme(Color(0xFFFD267A), corner = 22.dp, gradient = listOf(Color(0xFFFD267A), Color(0xFFFF6036))),
        "com.bereal.ft" to AppTheme(Color.White, Color.Black, corner = 10.dp),
        "com.microsoft.office.outlook" to AppTheme(Color(0xFF0F6CBD), corner = 6.dp),
        "com.google.android.calendar" to AppTheme(Color(0xFF1A73E8), corner = 22.dp),
        "com.samsung.android.calendar" to AppTheme(Color(0xFF3E91FF), corner = 22.dp),
        // more music & video
        "com.soundcloud.android" to AppTheme(Color(0xFFFF5500), corner = 6.dp),
        "com.aspiro.tidal" to AppTheme(Color.White, Color.Black, corner = 6.dp),
        "com.amazon.mp3" to AppTheme(Color(0xFF25D1DA), Color.Black, corner = 22.dp),
        "com.audible.application" to AppTheme(Color(0xFFF7991C), Color.Black, corner = 6.dp),
        "au.com.shiftyjelly.pocketcasts" to AppTheme(Color(0xFFF43E37), corner = 22.dp),
        "com.google.android.apps.podcasts" to AppTheme(Color(0xFF8AB4F8), Color.Black, corner = 22.dp),
        "com.disney.disneyplus" to AppTheme(Color(0xFF113CCF), corner = 6.dp),
        "com.amazon.avod.thirdpartyclient" to AppTheme(Color(0xFF00A8E1), corner = 6.dp),
        "com.wbd.stream" to AppTheme(Color(0xFF002BE7), corner = 6.dp),
        "com.shazam.android" to AppTheme(Color(0xFF0088FF), corner = 22.dp),
        // sports, travel, scooters
        "com.fotmob.android" to AppTheme(Color(0xFF00985F), corner = 10.dp),
        "com.sofascore.results" to AppTheme(Color(0xFF374DF5), corner = 10.dp),
        "de.motain.iliga" to AppTheme(Color(0xFF1A1A1A), Color.White, corner = 10.dp),
        "com.espn.score_center" to AppTheme(Color(0xFFD00000), corner = 6.dp),
        "com.limebike" to AppTheme(Color(0xFF00DD00), Color.Black, corner = 22.dp),
        "com.tier.app" to AppTheme(Color(0xFF0E1A50), corner = 22.dp),
        "com.ryanair.cheapflights" to AppTheme(Color(0xFF073590), corner = 8.dp),
        "com.booking" to AppTheme(Color(0xFF003B95), corner = 8.dp),
        "com.airbnb.android" to AppTheme(Color(0xFFFF385C), corner = 10.dp),
        "com.here.app.maps" to AppTheme(Color(0xFF00AFAA), corner = 22.dp),
        "cz.seznam.mapy" to AppTheme(Color(0xFF00AA00), corner = 10.dp),
        "com.sygic.aura" to AppTheme(Color(0xFF00A3FF), corner = 10.dp),
        "com.sec.android.app.clockpackage" to AppTheme(Color(0xFFFF9F0A), Color.Black, corner = 22.dp),
        "com.google.android.deskclock" to AppTheme(Color(0xFF8AB4F8), Color.Black, corner = 22.dp),
        "com.samsung.android.dialer" to AppTheme(Color(0xFF34C759), corner = 22.dp),
        "com.google.android.dialer" to AppTheme(Color(0xFF1A73E8), corner = 22.dp),
    )

    fun of(pkg: String?): AppTheme? = pkg?.let { themes[it] }
}
