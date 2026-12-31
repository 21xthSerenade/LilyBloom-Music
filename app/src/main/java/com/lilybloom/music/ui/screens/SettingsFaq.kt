package com.lilybloom.music.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import java.util.Locale

private data class FaqItem(val qId: String, val aId: String, val qEn: String, val aEn: String)
private data class FaqGroup(val titleId: String, val titleEn: String, val items: List<FaqItem>)

private val faqGroups = listOf(
    FaqGroup("Baru di versi ini", "New in this version", listOf(
        FaqItem("Apa yang baru?", "Dengar bersama sekarang punya tab Diblokir buat host, Tebak Lagu hint-nya 5 per game, video lirik gaya Code punya 27 bahasa pemrograman, Dynamic Island punya tombol romanisasi dan terjemahan, dan MV tetap bergerak di header lirik penuh.",
            "What is new?", "Listen Together now has a Banned tab for hosts, Song Guess gives 5 hints per game, Code lyric videos have 27 programming languages, Dynamic Island has romanization and translation buttons, and the MV keeps moving in the full-lyrics header."),
    )),
    FaqGroup("Dengar bersama", "Listen Together", listOf(
        FaqItem("Cara mulai gimana?", "Buka Dengar bersama, buat pesta, lalu bagikan kode, link, atau QR ke teman. Teman memasukkan kode itu buat masuk. Maksimal 30 orang per room di server resmi.",
            "How do I start?", "Open Listen Together, create a party, then share the code, link, or QR. Friends enter that code to join. Up to 30 people per room on the official server."),
        FaqItem("Siapa yang mengatur musik?", "Semua bisa, kecuali host menyalakan Hanya aku yang mengatur musik. Co-host bisa melihat toggle itu tapi hanya host yang bisa mengubahnya.",
            "Who controls the music?", "Everyone, unless the host turns on Only I control the music. Co-hosts can see that toggle but only the host can change it."),
        FaqItem("Kalau dikeluarkan host?", "Kamu tidak bisa masuk lagi ke room itu sampai host mengizinkan lagi dari tab Diblokir. Room baru dari host tetap bisa kamu masuki.",
            "What if the host removes me?", "You cannot rejoin that room until the host allows you back from the Banned tab. A new room from the host is fine to join."),
        FaqItem("Chat bisa kirim apa?", "Teks, foto, GIF, dan motion photo. Video biasa tidak bisa. Geser bubble ke kanan buat membalas, ketuk kutipan buat lompat ke pesan aslinya.",
            "What can chat send?", "Text, photos, GIFs, and motion photos. Regular video is not supported. Swipe a bubble right to reply, tap a quote to jump to the original."),
        FaqItem("Keluar aplikasi, masih di room?", "Masih. Kursimu disimpan sampai room berakhir maksimal 12 jam, selama kamu tidak menekan Keluar. Kalau semua orang keluar, room langsung dibubarkan.",
            "If I leave the app, am I still in?", "Yes. Your seat is kept until the room ends, at most 12 hours, unless you tap Leave. If everyone leaves, the room ends at once."),
    )),
    FaqGroup("Tebak Lagu", "Song Guess", listOf(
        FaqItem("Cara main Solo?", "Dengarkan potongan lagu lalu pilih jawaban dari lima pilihan. Salah dapat 0 poin. Hint total 5 per game, tidak refill.",
            "How does Solo work?", "Listen to a snippet and pick from five choices. Wrong answers score 0. You get 5 hints per game, no refill."),
        FaqItem("Cara main Duel?", "Tiap pemain menyumbang 1 sampai 5 lagu. Lagu sumbanganmu tidak akan jadi soal atau pilihan buatmu. Semua balapan dengan kecepatan masing-masing, skor dihitung server.",
            "How does Duel work?", "Each player contributes 1 to 5 songs. Your own songs never become your question or choices. Everyone races at their own pace, scores are calculated by the server."),
        FaqItem("Hint ngapain?", "Hint membuka petunjuk bertahap, misalnya artis atau artwork yang makin jelas, tapi mengurangi poin stage itu. Pakai seperlunya.",
            "What do hints do?", "Hints reveal clues step by step, like the artist or clearer artwork, but reduce that stage's points. Use them sparingly."),
    )),
    FaqGroup("Lirik dan tampilan", "Lyrics and display", listOf(
        FaqItem("Lirik telat atau kecepatan?", "Timing lirik mengikuti sumbernya persis. Romanisasi dan terjemahan menempel di baris aslinya. Kalau satu lagu meleset, itu data sumbernya, coba lagu lain buat membandingkan.",
            "Lyrics early or late?", "Lyric timing follows the source exactly. Romanization and translation sit on the original line. If one song is off, that is the source data; compare with another song."),
        FaqItem("Glass Stage itu apa?", "Mode player landscape dengan latar sampul atau foto sendiri yang bergerak mengikuti gerakan HP. Nyalakan dari player, atur latarnya di setup Glass Stage.",
            "What is Glass Stage?", "A landscape player mode with cover or your own photo background that moves with your phone. Turn it on from the player and set the background in Glass Stage setup."),
        FaqItem("HP terasa hangat?", "Matikan Liquid Glass di Pengaturan, bagian Performa. Itu efek kaca paling berat. Mode hemat blur juga membantu.",
            "Phone getting warm?", "Turn off Liquid Glass in Settings under Performance. It is the heaviest glass effect. Reduced blur helps too."),
    )),
    FaqGroup("Lainnya", "More", listOf(
        FaqItem("Video tidak jalan?", "Video tergantung jaringan, akun, dan perangkat. Di jaringan metered, video tidak dimuat selama kamu di mode Audio supaya kuota aman.",
            "Video not playing?", "Video depends on network, account, and device. On metered networks, video does not load while you stay in Audio mode, to protect your quota."),
        FaqItem("Label kualitas kok beda?", "Label mengikuti stream yang benar-benar diputar, bukan setting. Kalau sumbernya bukan lossless, aplikasi tidak akan mengaku lossless.",
            "Why does the quality label differ?", "The label follows the stream actually playing, not the setting. If the source is not lossless, the app will not claim lossless."),
    )),
)

@Composable
internal fun SettingsFaqSections() {
    val indonesian = Locale.getDefault().language == "in" || Locale.getDefault().language == "id"
    faqGroups.forEach { group ->
        SettingsGroup(header = if (indonesian) group.titleId else group.titleEn) {
            group.items.forEachIndexed { index, item ->
                if (index > 0) RowDivider()
                var open by remember(item.qEn) { mutableStateOf(false) }
                Column(
                    Modifier.fillMaxWidth().clickable { open = !open }
                        .padding(horizontal = ROW_INSET, vertical = 12.dp),
                ) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            text = if (indonesian) item.qId else item.qEn,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = if (open) "−" else "+",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (open) {
                        Text(
                            text = if (indonesian) item.aId else item.aEn,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
