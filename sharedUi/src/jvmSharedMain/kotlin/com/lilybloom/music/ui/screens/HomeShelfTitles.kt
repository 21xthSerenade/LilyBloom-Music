package com.lilybloom.music.ui.screens

import com.lilybloom.music.sharedui.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.lilybloom.music.data.model.Song
import java.util.Locale

@Composable
fun localizeShelfTitle(title: String): String {
    val remote = localizeRemoteLabel(title)
    if (remote != title) return remote
    val trimmed = title.trim()
    return when {
        trimmed.equals("Recents", ignoreCase = true) ||
            trimmed.equals("Recently played", ignoreCase = true) ||
            trimmed.equals("Gần đây", ignoreCase = true) ||
            trimmed.equals("最近", ignoreCase = true) ->
            stringResource(Res.string.shelf_recents)
        trimmed.equals("Playlists", ignoreCase = true) ||
            trimmed.equals("Danh sách phát", ignoreCase = true) ||
            trimmed.equals("再生リスト", ignoreCase = true) ->
            stringResource(Res.string.playlists)
        trimmed.equals("Albums", ignoreCase = true) ||
            trimmed.equals("Album", ignoreCase = true) ||
            trimmed.equals("アルバム", ignoreCase = true) ->
            stringResource(Res.string.albums)
        trimmed.equals("Artists", ignoreCase = true) ||
            trimmed.equals("Nghệ sĩ", ignoreCase = true) ||
            trimmed.equals("アーティスト", ignoreCase = true) ->
            stringResource(Res.string.artists)
        trimmed.equals("Subscriptions", ignoreCase = true) ||
            trimmed.equals("Đã đăng ký", ignoreCase = true) ||
            trimmed.equals("登録チャンネル", ignoreCase = true) ->
            stringResource(Res.string.subscriptions)
        trimmed.equals("Trending community playlists", ignoreCase = true) ||
            trimmed.equals("Danh sách phát cộng đồng thịnh hành", ignoreCase = true) ||
            trimmed.equals("Danh sách phát thịnh hành trong cộng đồng người dùng", ignoreCase = true) ||
            trimmed.equals("急上昇のコミュニティ再生リスト", ignoreCase = true) ->
            stringResource(Res.string.shelf_trending_community_playlists)
        trimmed.equals("Featured playlists for you", ignoreCase = true) ||
            trimmed.equals("Danh sách phát đề xuất cho bạn", ignoreCase = true) ||
            trimmed.equals("Danh sách phát nổi bật dành cho bạn", ignoreCase = true) ||
            trimmed.equals("おすすめの再生リスト", ignoreCase = true) ->
            stringResource(Res.string.shelf_featured_playlists_for_you)
        trimmed.equals("Quick picks", ignoreCase = true) ||
            trimmed.equals("Lựa chọn nhanh", ignoreCase = true) ||
            trimmed.equals("Chọn nhanh đài phát", ignoreCase = true) ||
            trimmed.equals("クイック ミックス", ignoreCase = true) ->
            stringResource(Res.string.shelf_quick_picks)
        trimmed.equals("Listen again", ignoreCase = true) ||
            trimmed.equals("Dengarkan lagi", ignoreCase = true) ||
            trimmed.equals("Putar ulang", ignoreCase = true) ||
            trimmed.equals("Nghe lại", ignoreCase = true) ||
            trimmed.equals("もう一度聴く", ignoreCase = true) ->
            stringResource(Res.string.shelf_listen_again)
        trimmed.equals("New albums & singles", ignoreCase = true) ||
            trimmed.equals("Albums & singles", ignoreCase = true) ||
            trimmed.equals("Album & single baru", ignoreCase = true) ||
            trimmed.equals("Album & đĩa đơn mới", ignoreCase = true) ||
            trimmed.equals("最新アルバム＆シングル", ignoreCase = true) ->
            stringResource(Res.string.shelf_new_albums_singles)
        trimmed.equals("Mixed for you", ignoreCase = true) ||
            trimmed.equals("Dành riêng cho bạn", ignoreCase = true) ||
            trimmed.equals("ミックス", ignoreCase = true) ->
            stringResource(Res.string.shelf_mixed_for_you)
        trimmed.startsWith("Similar to", ignoreCase = true) -> {
            val rest = trimmed.substring(10).trim()
            stringResource(Res.string.shelf_similar_to, rest)
        }
        trimmed.startsWith("Tương tự như", ignoreCase = true) -> {
            val rest = trimmed.substring(12).trim()
            stringResource(Res.string.shelf_similar_to, rest)
        }
        trimmed.equals("Forgotten favorites", ignoreCase = true) ||
            trimmed.equals("Giai điệu quen thuộc", ignoreCase = true) ||
            trimmed.equals("よく聴いたお気に入りの曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_forgotten_favorites)
        trimmed.equals("Recommended music videos", ignoreCase = true) ||
            trimmed.equals("Video âm nhạc đề xuất", ignoreCase = true) ||
            trimmed.equals("おすすめのミュージック ビデオ", ignoreCase = true) ->
            stringResource(Res.string.shelf_recommended_music_videos)
        trimmed.equals("From your library", ignoreCase = true) ||
            trimmed.equals("Từ thư viện của bạn", ignoreCase = true) ||
            trimmed.equals("ライブラリから", ignoreCase = true) ->
            stringResource(Res.string.shelf_from_your_library)
        trimmed.equals("Charts", ignoreCase = true) ||
            trimmed.equals("Bảng xếp hạng", ignoreCase = true) ||
            trimmed.equals("チャート", ignoreCase = true) ->
            stringResource(Res.string.shelf_charts)
        trimmed.equals("New releases", ignoreCase = true) ||
            trimmed.equals("Bản phát hành mới", ignoreCase = true) ||
            trimmed.equals("最新リリース", ignoreCase = true) ->
            stringResource(Res.string.shelf_new_releases)
        trimmed.equals("Top music videos", ignoreCase = true) ||
            trimmed.equals("Video âm nhạc hàng đầu", ignoreCase = true) ||
            trimmed.equals("人気のミュージック ビデオ", ignoreCase = true) ->
            stringResource(Res.string.shelf_top_music_videos)
        trimmed.equals("For you", ignoreCase = true) ||
            trimmed.equals("Dành cho bạn", ignoreCase = true) ||
            trimmed.equals("あなたへのおすすめ", ignoreCase = true) ->
            stringResource(Res.string.shelf_for_you)
        trimmed.equals("Hits today", ignoreCase = true) ||
            trimmed.equals("Today's Hits", ignoreCase = true) ||
            trimmed.equals("Bản hit hôm nay", ignoreCase = true) ||
            trimmed.equals("今日のヒット曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_hits_today)
        trimmed.equals("Artists on the rise", ignoreCase = true) ||
            trimmed.equals("Nghệ sĩ đang lên", ignoreCase = true) ->
            stringResource(Res.string.shelf_artists_on_the_rise)
        trimmed.equals("Concerts", ignoreCase = true) ||
            trimmed.equals("Buổi hòa nhạc", ignoreCase = true) ||
            trimmed.equals("コンサート", ignoreCase = true) ->
            stringResource(Res.string.shelf_concerts)
        trimmed.startsWith("Shorts", ignoreCase = true) ||
            trimmed.equals("Shorts nổi bật", ignoreCase = true) ||
            trimmed.equals("ショート", ignoreCase = true) ->
            stringResource(Res.string.shelf_shorts)
        trimmed.equals("Trending", ignoreCase = true) ||
            trimmed.equals("Thịnh hành", ignoreCase = true) ||
            trimmed.equals("急上昇", ignoreCase = true) ->
            stringResource(Res.string.shelf_trending)
        else -> title
    }
}
@Composable
internal fun localizeShelfSubtitle(subtitle: String): String {
    val trimmed = subtitle.trim()
    val lower = trimmed.lowercase(Locale.ROOT)
    return when {
        lower in TOP_TUNES_LABELS -> stringResource(Res.string.shelf_top_tunes_right_now)
        lower in FROM_COMMUNITY_LABELS -> stringResource(Res.string.shelf_from_the_community)
        lower in YOUTUBE_CHARTS_LABELS -> stringResource(Res.string.shelf_youtube_charts)
        else -> subtitle
    }
}

private val TOP_TUNES_LABELS = setOf(
    "top tunes right now", "giai điệu hàng đầu hiện nay", "注目の曲",
    "أفضل الألحان الآن", "angesagte titel", "temas del momento",
    "morceaux incontournables", "इस समय के ट्रेंडिंग गाने", "lagu populer saat ini",
    "brani del momento", "현재 인기 음악", "topnummers op dit moment",
    "najpopularniejsze teraz", "mais ouvidas do momento", "главные треки прямо сейчас",
    "topplåtar just nu", "เพลงยอดนิยมตอนนี้", "şu anın popüler parçaları",
    "当前热门金曲", "當前熱門金曲",
)

private val FROM_COMMUNITY_LABELS = setOf(
    "from the community", "từ cộng đồng", "コミュニティより", "من المجتمع",
    "aus der community", "de la comunidad", "de la communauté", "कम्युनिटी से",
    "dari komunitas", "dalla community", "커뮤니티 제공", "uit de community",
    "od społeczności", "da comunidade", "от сообщества", "från communityn",
    "จากชุมชน", "topluluktan", "来自社区", "來自社群",
)

private val YOUTUBE_CHARTS_LABELS = setOf(
    "youtube charts", "bảng xếp hạng youtube", "youtube チャート",
    "تصنيفات youtube", "youtube-charts", "listas de youtube",
    "classements youtube", "youtube चार्ट्स", "tangga lagu youtube",
    "classifiche di youtube", "youtube 차트", "youtube-hitlijsten",
    "listy przebojów youtube", "paradas do youtube", "чарты youtube",
    "youtube-topplistor", "youtube listeleri", "youtube 排行榜",
)

private val SONG_LABELS = setOf(
    "song", "titre", "morceau", "canción", "brano", "titel", "nummer",
    "utwór", "låt", "şarkı", "música", "lagu", "bài hát", "เพลง", "曲",
    "歌曲", "음악", "गाना", "أغنية", "трек",
)

private val SINGLE_LABELS = setOf(
    "single", "sencillo", "singolo", "singiel", "singel", "tekli",
    "シングル", "싱글", "单曲", "單曲", "ซิงเกิล", "đĩa đơn", "सिंगल",
    "أغنية منفردة", "сингл",
)

private val CHART_LABELS = setOf(
    "chart", "charts", "classement", "lista de éxitos", "classifica",
    "hitlijst", "listy przebojów", "topplista", "liste", "parada",
    "tangga lagu", "bảng xếp hạng", "チャート", "차트", "排行榜",
    "ชาร์ต", "चार्ट", "تصنيف", "чарты",
)

private val PLAYLIST_LABELS = setOf(
    "playlist", "lista de reproducción", "danh sách phát", "プレイリスト",
    "재생목록", "afspeellijst", "playlista", "spellista", "çalma listesi",
    "เพลย์ลิสต์", "प्लेलिस्ट", "قائمة تشغيل", "плейлист", "播放列表",
)

@Composable
internal fun localizeCardSubtitle(subtitle: String): String {
    if (subtitle.isBlank()) return subtitle
    val delimiter = " • "
    val parts = subtitle.split(delimiter)
    val songLabel = stringResource(Res.string.shelf_song_item)
    val singleLabel = stringResource(Res.string.shelf_single)
    val chartLabel = stringResource(Res.string.shelf_chart)
    val playlistLabel = stringResource(Res.string.playlist)
    val localizedParts = parts.map { part ->
        val trimmed = part.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val viewsCount = cardCount(trimmed, VIEW_SUFFIXES)
            ?: prefixedCount(trimmed, listOf("조회 " to "회", "ดู " to " ครั้ง"))
        val playsCount = cardCount(trimmed, PLAY_SUFFIXES)
            ?: prefixedCount(trimmed, listOf("재생 " to "회", "เล่น " to " ครั้ง"))
        val songsCount = cardCount(trimmed, SONG_SUFFIXES)
        when {
            lower in SONG_LABELS -> songLabel
            lower in SINGLE_LABELS -> singleLabel
            lower in CHART_LABELS -> chartLabel
            lower in PLAYLIST_LABELS -> playlistLabel
            viewsCount != null -> pluralStringResource(
                Res.plurals.card_view_count, pluralQuantity(viewsCount), viewsCount,
            )
            playsCount != null -> pluralStringResource(
                Res.plurals.card_play_count, pluralQuantity(playsCount), playsCount,
            )
            songsCount != null -> pluralStringResource(
                Res.plurals.card_song_count, pluralQuantity(songsCount), songsCount,
            )
            // Unknown parts are titles or proper names: keep them as sent.
            else -> part
        }
    }
    return localizedParts.joinToString(delimiter)
}

private val SONG_SUFFIXES = listOf(
    " songs", " song", " canciones", " canción", " morceaux", " morceau",
    " brani", " brano", " titel", " nummers", " nummer", " utworów",
    " utwory", " utwór", " låtar", " låt", " şarkı", " músicas", " música",
    " lagu", " bài hát", " เพลง", " 首歌曲", " 歌曲", " 曲", "곡",
    " गाने", " गाना", " أغنية", " أغانٍ", " треков", " трека", " трек",
)

private val PLAY_SUFFIXES = listOf(
    " plays", " play", " reproducciones", " reproducción", " écoutes",
    " écoute", " riproduzioni", " riproduzione", " wiedergaben",
    " wiedergabe", " afspeelbeurten", " afspeelbeurt", " odtworzeń",
    " odtworzenia", " spelningar", " spelning", " oynatma", " reproduções",
    " reprodução", " diputar", " lượt phát", " 回再生", "回再生",
    " 次播放", " बार सुना गया", " مرة تشغيل", " مرات تشغيل",
    " прослушиваний", " прослушивания",
)

private val VIEW_SUFFIXES = listOf(
    " views", " view", " vistas", " vista", " vues", " vue",
    " visualizzazioni", " visualizzazione", " aufrufe", " aufruf",
    " weergaven", " weergave", " wyświetleń", " wyświetlenia",
    " visningar", " visning", " görüntüleme", " visualizações",
    " visualização", " tayangan", " lượt xem", " 回視聴", "回視聴",
    " 次观看", " 次觀看", " बार देखा गया", " مشاهدة", " مشاهدات",
    " просмотров", " просмотра",
)

/** Exact integers keep their value; compact counts take the large-count form. */
internal fun pluralQuantity(count: String): Int {
    val compact = count.trim()
    val grouped = Regex("""\d{1,3}([.,\s]\d{3})+""")
    val digits = when {
        compact.all { it.isDigit() } -> compact
        grouped.matches(compact) -> compact.filter { it.isDigit() }
        else -> return 1_000_000
    }
    return digits.toLongOrNull()?.coerceIn(0, Int.MAX_VALUE.toLong())?.toInt() ?: 1_000_000
}

private fun prefixedCount(value: String, pairs: List<Pair<String, String>>): String? {
    for ((prefix, suffix) in pairs) {
        if (value.startsWith(prefix) && value.endsWith(suffix) &&
            value.length > prefix.length + suffix.length
        ) {
            val count = value.removePrefix(prefix).removeSuffix(suffix).trim()
            if (count.any { it.isDigit() }) return count
        }
    }
    return null
}

/** Known server category and editorial labels, localized at the display boundary. */
@Composable
fun localizeRemoteLabel(title: String): String {
    val normalized = title.trim().trim('!', '¡', '！', '。').trim().lowercase(Locale.ROOT)
    return when (normalized) {
        "endonezya popu", "indonesian pop", "indonesische pop", "indonesischer pop", "indonesisk pop", "indonezyjski pop", "pop indonesia", "pop indonesiano", "pop indonesio", "pop indonésienne", "pop indonésio", "индонезийский поп", "بوب إندونيسي", "इंडोनेशियाई पॉप", "ป๊อปอินโดนีเซีย", "インドネシアン・ポップ", "印尼流行", "印度尼西亚流行", "인도네시아 팝" -> stringResource(Res.string.category_indonesian_pop)
        "podsumowanie", "recap", "recapitulação", "rekap", "resumen", "riepilogo", "récap", "rückblick", "sammanfattning", "terugblik", "tổng kết", "özet", "итоги", "ملخص", "रिकैप", "สรุป", "まとめ", "回顧", "回顾", "리캡" -> stringResource(Res.string.category_recap)
        "gamen", "gaming", "giochi", "gry", "jeux vidéo", "jogos", "oyun", "spel", "trò chơi", "videojuegos", "игры", "ألعاب", "गेमिंग", "เกม", "ゲーム", "游戏", "遊戲", "게임" -> stringResource(Res.string.category_gaming)
        "feest", "fest", "festa", "fiesta", "fête", "impreza", "parti", "party", "pesta", "tiệc tùng", "вечеринка", "حفلات", "पार्टी", "ปาร์ตี้", "パーティー", "派对", "派對", "파티" -> stringResource(Res.string.category_party)
        "blues", "блюз", "بلوز", "ब्लूज़", "บลูส์", "ブルース", "蓝调", "藍調", "블루스" -> stringResource(Res.string.category_blues)
        "dangdut", "дангдут", "دانغدوت", "डांगडुट", "ดันดุต", "ダンドゥット", "당둣" -> stringResource(Res.string.category_dangdut)
        "decades", "decenni", "decennia", "dekade", "dekady", "décadas", "décennies", "jahrzehnte", "on yıllar", "thập niên", "årtionden", "десятилетия", "عقود", "दशक", "ทศวรรษ", "年代", "年代別", "시대별" -> stringResource(Res.string.category_decades)
        "endonezya rocku", "indonesian rock", "indonesische rock", "indonesischer rock", "indonesisk rock", "indonezyjski rock", "rock indonesia", "rock indonesiano", "rock indonesio", "rock indonésien", "rock indonésio", "индонезийский рок", "روك إندونيسي", "इंडोनेशियाई रॉक", "ร็อกอินโดนีเซีย", "インドネシアン・ロック", "印尼搖滾", "印度尼西亚摇滚", "인도네시아 록" -> stringResource(Res.string.category_indonesian_rock)
        "k-pop", "kpop", "k pop", "كي-بوب", "के-पॉप" -> stringResource(Res.string.category_k_pop)
        "pop", "поп", "بوب", "पॉप", "ป๊อป", "ポップ", "流行", "팝" -> stringResource(Res.string.category_pop)
        "reggae & caribbean", "reggae & caribe", "reggae & cariben", "reggae & karibia", "reggae & karibien", "reggae & karibik", "reggae e caraibi", "reggae e caribe", "reggae et caraïbes", "reggae i karaiby", "reggae ve karayipler", "reggae y caribe", "регги и карибы", "ريغي وكاريبي", "रेगे और कैरिबियन", "เร็กเก้และแคริบเบียน", "レゲエ＆カリビアン", "雷鬼与加勒比", "雷鬼與加勒比海", "레게 & 카리브해" -> stringResource(Res.string.category_reggae_caribbean)
        "nhạc thái", "tailandés", "tailandês", "tajskie", "tayland müziği", "thai", "thailand", "thailandese", "thailändisch", "thailändskt", "thais", "thaï", "тайская музыка", "موسيقى تايلاندية", "थाई", "เพลงไทย", "タイ", "泰国音乐", "泰國音樂", "태국 음악" -> stringResource(Res.string.category_thai)
        "country & americana", "country e americana", "country et americana", "country i americana", "country ve americana", "country y americana", "кантри и американа", "كانتري وأمريكانا", "कंट्री और अमेरिकाना", "คันทรีและอเมริกานา", "カントリー＆アメリカーナ", "乡村与 americana", "鄉村與 americana", "컨트리와 아메리카나" -> stringResource(Res.string.category_country_americana)
        "favoris pour toujours", "favorit selamanya", "favoriter för alltid", "favoritos de siempre", "favoritos para sempre", "forever favorites", "forever favourites", "favorites forever", "favourites forever", "forever favorite", "forever favourite", "für immer favoriten", "preferiti per sempre", "sonsuza dek favoriler", "ulubione na zawsze", "voor altijd favoriet", "yêu thích mãi mãi", "любимое навсегда", "المفضلة إلى الأبد", "हमेशा के पसंदीदा", "รายการโปรดตลอดไป", "ずっとお気に入り", "永远的最爱", "永遠的最愛", "영원한 즐겨찾기" -> stringResource(Res.string.shelf_forever_favorites)
        else -> title
    }
}

private fun cardCount(value: String, suffixes: List<String>): String? {
    val lower = value.lowercase(Locale.ROOT)
    val suffix = suffixes.sortedByDescending { it.length }
        .firstOrNull { lower.endsWith(it) } ?: return null
    return value.dropLast(suffix.length).trim().takeIf { count ->
        count.any { it.isDigit() }
    }
}
