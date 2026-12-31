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
        FaqItem("Apa yang baru?", "Dengar bersama kini memiliki tab Diblokir untuk host, hint Tebak Lagu berjumlah 5 per permainan, video lirik gaya Code memiliki 27 bahasa pemrograman, Dynamic Island memiliki tombol romanisasi dan terjemahan, serta MV tetap bergerak pada header lirik penuh.",
            "What is new?", "Listen Together now has a Banned tab for hosts, Song Guess gives 5 hints per game, Code lyric videos have 27 programming languages, Dynamic Island has romanization and translation buttons, and the MV keeps moving in the full-lyrics header."),
    )),
    FaqGroup("Dengar bersama", "Listen Together", listOf(
        FaqItem("Bagaimana cara memulainya?", "Buka Dengar bersama, buat pesta, kemudian bagikan kode, tautan, atau QR kepada teman. Teman memasukkan kode tersebut untuk bergabung. Maksimal 30 orang per ruangan pada server resmi.",
            "How do I start?", "Open Listen Together, create a party, then share the code, link, or QR. Friends enter that code to join. Up to 30 people per room on the official server."),
        FaqItem("Siapa yang mengatur musik?", "Semua anggota dapat mengatur musik, kecuali host mengaktifkan Hanya aku yang mengatur musik. Co-host dapat melihat pengaturan tersebut, tetapi hanya host yang dapat mengubahnya.",
            "Who controls the music?", "Everyone, unless the host turns on Only I control the music. Co-hosts can see that toggle but only the host can change it."),
        FaqItem("Apa yang terjadi jika dikeluarkan oleh host?", "Anda tidak dapat bergabung kembali ke ruangan tersebut sampai host mengizinkan kembali melalui tab Diblokir. Ruangan baru dari host tetap dapat Anda masuki.",
            "What if the host removes me?", "You cannot rejoin that room until the host allows you back from the Banned tab. A new room from the host is fine to join."),
        FaqItem("Apa saja yang dapat dikirim melalui chat?", "Teks, foto, GIF, dan motion photo. Video biasa tidak didukung. Geser gelembung pesan ke kanan untuk membalas, ketuk kutipan untuk menuju pesan aslinya.",
            "What can chat send?", "Text, photos, GIFs, and motion photos. Regular video is not supported. Swipe a bubble right to reply, tap a quote to jump to the original."),
        FaqItem("Apakah saya tetap berada di ruangan setelah keluar dari aplikasi?", "Ya. Tempat Anda disimpan sampai ruangan berakhir, maksimal 12 jam, selama Anda tidak menekan Keluar. Apabila semua anggota keluar, ruangan langsung dibubarkan.",
            "If I leave the app, am I still in?", "Yes. Your seat is kept until the room ends, at most 12 hours, unless you tap Leave. If everyone leaves, the room ends at once."),
    )),
    FaqGroup("Tebak Lagu", "Song Guess", listOf(
        FaqItem("Bagaimana cara bermain Solo?", "Dengarkan potongan lagu, kemudian pilih jawaban dari lima pilihan. Jawaban salah memperoleh 0 poin. Hint berjumlah 5 per permainan dan tidak terisi kembali.",
            "How does Solo work?", "Listen to a snippet and pick from five choices. Wrong answers score 0. You get 5 hints per game, no refill."),
        FaqItem("Bagaimana cara bermain Duel?", "Setiap pemain menyumbang 1 sampai 5 lagu. Lagu sumbangan Anda tidak akan menjadi soal atau pilihan untuk Anda. Semua pemain berlomba dengan kecepatan masing-masing dan skor dihitung oleh server.",
            "How does Duel work?", "Each player contributes 1 to 5 songs. Your own songs never become your question or choices. Everyone races at their own pace, scores are calculated by the server."),
        FaqItem("Apa fungsi hint?", "Hint membuka petunjuk secara bertahap, misalnya artis atau artwork yang semakin jelas, tetapi mengurangi poin pada stage tersebut. Gunakan seperlunya.",
            "What do hints do?", "Hints reveal clues step by step, like the artist or clearer artwork, but reduce that stage's points. Use them sparingly."),
    )),
    FaqGroup("Lirik dan tampilan", "Lyrics and display", listOf(
        FaqItem("Mengapa lirik terasa terlambat atau terlalu cepat?", "Waktu lirik mengikuti sumbernya secara persis. Romanisasi dan terjemahan melekat pada baris aslinya. Apabila satu lagu tidak tepat, hal tersebut berasal dari data sumbernya. Silakan bandingkan dengan lagu lain.",
            "Lyrics early or late?", "Lyric timing follows the source exactly. Romanization and translation sit on the original line. If one song is off, that is the source data; compare with another song."),
        FaqItem("Apa itu Glass Stage?", "Mode pemutar lanskap dengan latar sampul atau foto sendiri yang bergerak mengikuti gerakan ponsel. Aktifkan dari pemutar dan atur latarnya pada pengaturan Glass Stage.",
            "What is Glass Stage?", "A landscape player mode with cover or your own photo background that moves with your phone. Turn it on from the player and set the background in Glass Stage setup."),
        FaqItem("Mengapa ponsel terasa hangat?", "Matikan Liquid Glass pada Pengaturan, bagian Performa. Efek kaca tersebut adalah yang paling berat. Mode hemat blur juga dapat membantu.",
            "Phone getting warm?", "Turn off Liquid Glass in Settings under Performance. It is the heaviest glass effect. Reduced blur helps too."),
    )),
    FaqGroup("Lainnya", "More", listOf(
        FaqItem("Mengapa video tidak dapat diputar?", "Video bergantung pada jaringan, akun, dan perangkat. Pada jaringan metered, video tidak dimuat selama Anda berada dalam mode Audio agar kuota tetap aman.",
            "Video not playing?", "Video depends on network, account, and device. On metered networks, video does not load while you stay in Audio mode, to protect your quota."),
        FaqItem("Mengapa label kualitas berbeda?", "Label mengikuti stream yang benar-benar diputar, bukan pengaturan. Apabila sumbernya bukan lossless, aplikasi tidak akan mengklaim lossless.",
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
