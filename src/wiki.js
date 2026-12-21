import '@fontsource-variable/instrument-sans';
import '@fontsource/cormorant-garamond/latin-500.css';
import '@fontsource/cormorant-garamond/latin-600.css';
import '@fontsource/ibm-plex-mono/latin-400.css';
import '@fontsource/ibm-plex-mono/latin-500.css';
import './wiki.css';

const root = document.documentElement;
const systemTheme = matchMedia('(prefers-color-scheme: dark)');
let japaneseFontsPromise = null;
function loadJapaneseFonts() {
  if (!japaneseFontsPromise) {
    japaneseFontsPromise = Promise.all([
      import('@fontsource/noto-sans-jp/400.css'),
      import('@fontsource/noto-sans-jp/500.css'),
      import('@fontsource/noto-sans-jp/700.css'),
      import('@fontsource/shippori-mincho/500.css'),
      import('@fontsource/shippori-mincho/600.css')
    ]).catch(() => null);
  }
  return japaneseFontsPromise;
}

const UI = {
  en: { language:'Language', system:'System', light:'Light', dark:'Dark', home:'Home', download:'Download', report:'Report a bug', eyebrow:'LILYBLOOM MUSIC · WIKI', title:'Everything, from zero.', lede:'Every LilyBloom feature explained step by step, plus fixes for the problems people actually hit.', releaseTitle:'Up to date with the current release.', releaseBody:'This wiki describes LilyBloom as it is now, including the newest features. Where an older build behaved differently, the troubleshooting chapter says so.', badgePublic:'Current release', badgeNext:'Android only', search:'Search the wiki…', contents:'Contents', results:(n)=>`${n} section${n===1?'':'s'} match your search.`, noResults:'Nothing matches that search yet. Try a shorter word, like “lyrics”, “poster”, or “overlay”.', clear:'Clear search' },
  id: { language:'Bahasa', system:'Sistem', light:'Terang', dark:'Gelap', home:'Beranda', download:'Unduh', report:'Lapor bug', eyebrow:'LILYBLOOM MUSIC · WIKI', title:'Semuanya, dari nol.', lede:'Semua fitur LilyBloom dijelaskan langkah demi langkah, plus solusi masalah yang benar-benar sering ditemui.', releaseTitle:'Sesuai rilis terbaru.', releaseBody:'Wiki ini menjelaskan LilyBloom versi sekarang, termasuk fitur terbarunya. Kalau build lama perilakunya beda, bab troubleshoot menyebutkannya.', badgePublic:'Rilis sekarang', badgeNext:'Khusus Android', search:'Cari di wiki…', contents:'Daftar isi', results:(n)=>`${n} bagian cocok dengan pencarianmu.`, noResults:'Belum ada yang cocok. Coba kata yang lebih pendek, misalnya “lirik”, “poster”, atau “overlay”.', clear:'Hapus pencarian' },
  ja: { language:'言語', system:'システム', light:'ライト', dark:'ダーク', home:'ホーム', download:'ダウンロード', report:'バグ報告', eyebrow:'LILYBLOOM MUSIC · WIKI', title:'ゼロから、すべてを。', lede:'LilyBloomの全機能を順を追って説明し、よくある問題の対処法もまとめました。', releaseTitle:'最新リリースに対応。', releaseBody:'このWikiは最新機能を含む現在のLilyBloomを説明します。古いビルドで挙動が違う場合は、トラブルシューティングで触れています。', badgePublic:'現在のリリース', badgeNext:'Android専用', search:'Wikiを検索…', contents:'目次', results:(n)=>`検索に一致するセクション: ${n}件`, noResults:'一致する内容がありません。「歌詞」「ポスター」「オーバーレイ」など短い言葉で試してください。', clear:'検索をクリア' }
};

const S = (h, b, items) => ({ h, b, items: items || [] });
const CHAPTERS = [
{
  id:'start', img:'trust-home', cap:{en:'Home',id:'Beranda',ja:'ホーム'},
  title:{en:'Start here: download, install, update',id:'Mulai di sini: unduh, install, update',ja:'はじめに: ダウンロード・インストール・更新'},
  intro:{en:'LilyBloom Music is a free, open-source Android music player. Your sound in bloom. No account with us, no paywall, no feature gate.',id:'LilyBloom Music adalah pemutar musik Android gratis dan open source. Your sound in bloom. Tanpa akun, tanpa paywall, tanpa gate fitur.',ja:'LilyBloom Musicは無料のオープンソースAndroid音楽プレイヤーです。Your sound in bloom. アカウントも課金も機能制限もありません。'},
  sections:[
    S({en:'Pick the right APK',id:'Pilih APK yang benar',ja:'正しいAPKを選ぶ'},
      {en:'Download only from the official GitHub Release. Most phones today are 64-bit.',id:'Unduh hanya dari GitHub Release resmi. Kebanyakan HP sekarang 64-bit.',ja:'公式GitHub Releaseからのみダウンロードしてください。現在のスマホはほぼ64ビットです。'},
      {en:['**64-bit (arm64-v8a)** — recommended for almost every phone from the last decade.','**32-bit (armeabi-v7a)** — older or very low-end phones only.','**x86_64** — emulators and specific devices.','**Universal** — larger fallback that contains every architecture; use it if you are unsure.'],
       id:['**64-bit (arm64-v8a)** — disarankan untuk hampir semua HP sepuluh tahun terakhir.','**32-bit (armeabi-v7a)** — hanya HP lama atau sangat low-end.','**x86_64** — emulator dan perangkat tertentu.','**Universal** — fallback lebih besar berisi semua arsitektur; pakai ini kalau ragu.'],
       ja:['**64ビット (arm64-v8a)** — 過去10年のほぼ全てのスマホに推奨。','**32ビット (armeabi-v7a)** — 古い、または低スペック端末のみ。','**x86_64** — エミュレータや特定端末向け。','**Universal** — 全アーキテクチャ入りの大きなフォールバック。迷ったらこれを。']}),
    S({en:'Install it',id:'Install',ja:'インストール'},
      {en:'LilyBloom is not on the Play Store, so Android asks once whether your browser or file manager may install apps. That prompt is normal for direct APKs.',id:'LilyBloom tidak ada di Play Store, jadi Android bertanya sekali apakah browser atau file manager boleh menginstall aplikasi. Prompt itu normal untuk APK langsung.',ja:'LilyBloomはPlay Storeにないため、ブラウザやファイルマネージャーのインストール許可を一度だけ聞かれます。直接APKでは通常の表示です。'},
      {en:['Download the APK, open it, allow installs from that app if asked, then tap Install.','A Play Protect scan during install or update is normal — let it finish; it is a scan, not a block.','If Play Protect hard-blocks with no “install anyway” option, you have an old build. Download the current release instead.'],
       id:['Unduh APK, buka, izinkan install dari aplikasi itu kalau diminta, lalu ketuk Install.','Pindaian Play Protect saat install atau update itu normal — biarkan selesai; itu pindaian, bukan blokir.','Kalau Play Protect memblokir keras tanpa pilihan “tetap install”, itu build lama. Unduh rilis terbaru.'],
       ja:['APKをダウンロードして開き、求められたらそのアプリからのインストールを許可して「インストール」をタップ。','インストールや更新時のPlay Protectスキャンは正常です。終わるまで待ってください。ブロックではありません。','「それでもインストール」が出ずに完全ブロックされる場合は古いビルドです。最新リリースをダウンロードしてください。']}),
    S({en:'Permissions, honestly',id:'Izin, sejujurnya',ja:'権限について、正直に'},
      {en:'LilyBloom asks only for what a feature needs, when you turn that feature on.',id:'LilyBloom hanya meminta izin yang dibutuhkan fitur, saat fitur itu kamu nyalakan.',ja:'LilyBloomは機能を有効にしたときに、その機能に必要な権限だけを求めます。'},
      {en:['**Display over other apps (overlay)** — Floating Lyrics and Dynamic Island.','**Notifications / full-screen intent** — ambient lock-screen lyrics.','**Microphone** — only while Recognize song is listening.','**Install packages** — the built-in updater installing a new release.','**Local media** — playing music files stored on your phone.','No Accessibility service and no notification listener are used.'],
       id:['**Tampil di atas aplikasi lain (overlay)** — Floating Lyrics dan Dynamic Island.','**Notifikasi / full-screen intent** — lirik ambient di lock screen.','**Mikrofon** — hanya saat Kenali lagu mendengarkan.','**Install paket** — updater bawaan memasang rilis baru.','**Media lokal** — memutar file musik di HP kamu.','Tidak memakai Accessibility service dan tidak memakai notification listener.'],
       ja:['**他のアプリの上に表示（オーバーレイ）** — フローティング歌詞とDynamic Island。','**通知 / フルスクリーンインテント** — ロック画面のアンビエント歌詞。','**マイク** — 曲認識が聞いている間だけ。','**パッケージのインストール** — 内蔵アップデーター用。','**ローカルメディア** — 端末内の音楽ファイル再生用。','Accessibilityサービスも通知リスナーも使いません。']}),
    S({en:'First run and updates',id:'Pertama jalan dan update',ja:'初回起動と更新'},
      {en:'Sign in with your YouTube Music account to stream, or skip it and play local files. Home, Explore, Radio, Library, and Search are the five main tabs.',id:'Masuk dengan akun YouTube Music untuk streaming, atau lewati dan putar file lokal. Home, Explore, Radio, Library, dan Search adalah lima tab utama.',ja:'YouTube Musicアカウントでログインしてストリーミングするか、スキップしてローカルファイルを再生できます。Home、Explore、Radio、Library、Searchが5つのメインタブです。'},
      {en:['Updates come from GitHub Releases; the in-app updater checks, downloads the same architecture, and installs over the old version. Your library and settings stay.','Android only — there is no iOS, desktop, or web player.'],
       id:['Update datang dari GitHub Releases; updater di aplikasi mengecek, mengunduh arsitektur yang sama, dan memasang menimpa versi lama. Library dan pengaturan tetap.','Khusus Android — tidak ada player iOS, desktop, atau web.'],
       ja:['更新はGitHub Releasesから。アプリ内アップデーターが確認し、同じアーキテクチャをダウンロードして上書きインストールします。ライブラリと設定は残ります。','Android専用です。iOS・デスクトップ・Web版はありません。']})
  ]
},
{
  id:'player', img:'hero-player', cap:{en:'Player',id:'Player',ja:'プレイヤー'},
  title:{en:'Player and lyrics',id:'Player dan lirik',ja:'プレイヤーと歌詞'},
  intro:{en:'The player is the heart of LilyBloom: artwork or vinyl, synced karaoke lyrics, and controls that stay readable in light and dark mode.',id:'Player adalah jantung LilyBloom: artwork atau vinyl, lirik karaoke sinkron, dan kontrol yang tetap terbaca di mode terang dan gelap.',ja:'プレイヤーはLilyBloomの中心です。アートワークまたはレコード、同期カラオケ歌詞、ライトでもダークでも読みやすいコントロール。'},
  sections:[
    S({en:'Playing music',id:'Memutar musik',ja:'音楽を再生する'},
      {en:'Stream from YouTube Music after signing in, play downloads and cached songs offline, or play local files. Queue, shuffle, repeat, like, and download live in the player and its three-dot menu — including shortcuts to Poster and Lyric video.',id:'Streaming dari YouTube Music setelah masuk, putar unduhan dan lagu cache offline, atau putar file lokal. Antrean, shuffle, repeat, suka, dan unduh ada di player dan menu titik tiganya — termasuk pintasan ke Poster dan Video lirik.',ja:'ログイン後はYouTube Musicからストリーミング、ダウンロードやキャッシュはオフライン再生、ローカルファイルも再生できます。キュー、シャッフル、リピート、いいね、ダウンロードはプレイヤーと三点メニューに。ポスターと歌詞動画へのショートカットもあります。'},
      {en:['Artwork view or spinning vinyl view — switch in Appearance.','The wavy progress bar is clean white in both themes; transport icons stay white over dark artwork even in light mode.','Best Part jumps straight to the chorus when a song supports it.'],
       id:['Tampilan artwork atau vinyl berputar — ganti di Penampilan.','Progress bar bergelombang putih bersih di dua tema; ikon transport tetap putih di atas artwork gelap walau mode terang.','Best Part langsung melompat ke chorus kalau lagunya mendukung.'],
       ja:['アートワーク表示か回転レコード表示かは「外観」で切り替え。','波型プログレスバーは両テーマでクリーンな白。ライトモードでも暗いアートワーク上の操作アイコンは白のまま。','Best Partは対応曲でサビへ直接ジャンプします。']}),
    S({en:'Synced lyrics, translation, romanization',id:'Lirik sinkron, terjemahan, romanisasi',ja:'同期歌詞・翻訳・ローマ字'},
      {en:'Lyrics highlight line by line and word by word in time with the song. Tap a line to seek to it.',id:'Lirik menyorot baris demi baris dan kata demi kata mengikuti lagu. Ketuk baris untuk melompat ke sana.',ja:'歌詞は曲に合わせて行ごと・単語ごとにハイライトされます。行をタップするとそこへシークします。'},
      {en:['**Translate** shows the translation under the original line — it never replaces it.','**Romanization** adds a readable pronunciation line for scripts like Japanese, Korean, or Chinese.','Lyrics come from multiple sources. If a song shows the wrong lyrics or timing, switch the provider in the player — the choice is remembered per song.'],
       id:['**Terjemahan** tampil di bawah baris asli — tidak pernah menggantikannya.','**Romanisasi** menambah baris pelafalan yang terbaca untuk aksara seperti Jepang, Korea, atau Mandarin.','Lirik datang dari banyak sumber. Kalau lirik atau timing-nya salah, ganti provider di player — pilihan diingat per lagu.'],
       ja:['**翻訳**は原文の下に表示され、置き換えることはありません。','**ローマ字**は日本語・韓国語・中国語などの読み方を追加します。','歌詞は複数ソースから取得します。歌詞やタイミングが違う場合はプレイヤーでプロバイダーを切り替えてください。曲ごとに記憶されます。']}),
    S({en:'Lyric styles',id:'Gaya lirik',ja:'歌詞スタイル'},
      {en:'Default plus 18 motion styles — karaoke sweep, word rise, wave, zoom, blur, glitch, bounce, typewriter, flip, rotate, and more. The same styles work in the player, fullscreen lyrics, Floating Lyrics settings, and the lyric-video studio, with a live preview picker.',id:'Default plus 18 gaya gerak — karaoke sweep, word rise, wave, zoom, blur, glitch, bounce, typewriter, flip, rotate, dan lainnya. Gaya yang sama jalan di player, lirik fullscreen, pengaturan Floating Lyrics, dan studio video lirik, dengan pemilih preview langsung.',ja:'Default＋18種のモーションスタイル。カラオケスイープ、ワードライズ、ウェーブ、ズーム、ぼかし、グリッチ、バウンス、タイプライター、フリップ、回転など。プレイヤー、全画面歌詞、フローティング歌詞設定、歌詞動画スタジオで共通、ライブプレビュー付きピッカーで選べます。'},
      {en:['Timing stays precise in every style — the highlight lands on the sung word, not near it.'],
       id:['Timing tetap presisi di semua gaya — sorotan mendarat tepat di kata yang dinyanyikan.'],
       ja:['全スタイルでタイミングは正確。ハイライトは歌われている単語にぴったり合います。']})
  ]
},
{
  id:'overlays', img:'showcase-floating-lyrics', cap:{en:'Floating Lyrics',id:'Floating Lyrics',ja:'フローティング歌詞'},
  title:{en:'Floating Lyrics, Dynamic Island, ambient, widget',id:'Floating Lyrics, Dynamic Island, ambient, widget',ja:'フローティング歌詞・Dynamic Island・アンビエント・ウィジェット'},
  intro:{en:'Lyrics that follow you out of the app — over other apps, around the camera, on the lock screen, and on the home screen. All of these need the overlay or notification permission described in Start here.',id:'Lirik yang mengikutimu keluar aplikasi — di atas aplikasi lain, mengelilingi kamera, di lock screen, dan di home screen. Semuanya butuh izin overlay atau notifikasi yang dijelaskan di Mulai di sini.',ja:'アプリの外まで付いてくる歌詞。他のアプリの上、カメラの周り、ロック画面、ホーム画面で。いずれも「はじめに」のオーバーレイ／通知権限が必要です。'},
  sections:[
    S({en:'Floating Lyrics',id:'Floating Lyrics',ja:'フローティング歌詞'},
      {en:'A small lily bubble floats over other apps. Tap it and a lyric popup opens with the active line centered, context lines softly blurred, progress, and transport controls.',id:'Bubble lily kecil melayang di atas aplikasi lain. Ketuk dan popup lirik terbuka dengan baris aktif di tengah, baris konteks blur tipis, progress, dan kontrol transport.',ja:'小さなユリのバブルが他のアプリの上に浮かびます。タップすると歌詞ポップアップが開き、現在の行が中央に、前後の行は薄くぼけて、プログレスと操作ボタンが表示されます。'},
      {en:['Drag the corner handle to resize; more lyric lines appear as the popup grows, active line always centered.','Scroll the lyrics by hand to peek ahead — it glides back to the active line after a moment.','The gear opens settings: lyric style dropdown, translate, romanization, size, and colors that follow your theme.','The X closes only the popup. The bubble stays pinned at the corner to reopen it.'],
       id:['Seret pegangan pojok untuk resize; baris lirik bertambah saat popup membesar, baris aktif selalu di tengah.','Scroll lirik manual untuk mengintip ke depan — dia meluncur balik ke baris aktif setelah sesaat.','Gerigi membuka pengaturan: dropdown gaya lirik, terjemahan, romanisasi, ukuran, dan warna mengikuti tema.','X hanya menutup popup. Bubble tetap nempel di pojok untuk membukanya lagi.'],
       ja:['角のハンドルをドラッグしてリサイズ。大きくすると行数が増え、現在の行は常に中央。','歌詞を手でスクロールして先を見ることも可能。少しすると現在の行へ戻ります。','歯車から設定: 歌詞スタイル、翻訳、ローマ字、サイズ、テーマ連動カラー。','Xはポップアップだけを閉じます。バブルは角に残り、再度開けます。']}),
    S({en:'Dynamic Island',id:'Dynamic Island',ja:'Dynamic Island'},
      {en:'A capsule sits around the front camera. Tap it and it expands into a card below the status bar with artwork, title, artist, the running lyric line, wavy progress, and transport. Tap outside to collapse.',id:'Kapsul duduk mengelilingi kamera depan. Ketuk dan dia mengembang jadi kartu di bawah status bar berisi artwork, judul, artis, baris lirik berjalan, progress bergelombang, dan transport. Ketuk di luar untuk menutup.',ja:'フロントカメラの周りにカプセルが座ります。タップでステータスバーの下にカードが展開し、アートワーク、タイトル、アーティスト、現在の歌詞、波型プログレス、操作ボタンが表示されます。外をタップで閉じます。'},
      {en:['Calibrate position and size once for your camera cutout; the expanded card always floors below the status bar and camera with a thin gap.','Idle auto-hide can tuck the capsule away after a set time.','Android limit: system notification icons can still draw above the mini capsule — the status bar layer belongs to the system, and no app overlay can cover it without Accessibility, which LilyBloom deliberately does not use.'],
       id:['Kalibrasi posisi dan ukuran sekali untuk lubang kameramu; kartu terbuka selalu berhenti di bawah status bar dan kamera dengan jarak tipis.','Auto-hide bisa menyembunyikan kapsul setelah waktu tertentu.','Batas Android: ikon notifikasi sistem tetap bisa tampil di atas mini capsule — layer status bar milik sistem, dan overlay aplikasi tidak bisa menutupnya tanpa Accessibility, yang sengaja tidak dipakai LilyBloom.'],
       ja:['カメラ穴に合わせて位置とサイズを一度調整。展開カードは常にステータスバーとカメラの下に薄い隙間を空けて止まります。','アイドル自動非表示で、一定時間後にカプセルを隠せます。','Androidの制限: システム通知アイコンはミニカプセルの上に表示される場合があります。ステータスバーはシステムのレイヤーで、Accessibilityなしでは覆えません。LilyBloomは意図的に使いません。']}),
    S({en:'Ambient lock screen',id:'Ambient lock screen',ja:'アンビエント・ロック画面'},
      {en:'When the screen wakes, ambient shows full-screen artwork with karaoke lyrics, translate and romanization under the original, and progress — without unlocking into the app.',id:'Saat layar bangun, ambient menampilkan artwork fullscreen dengan lirik karaoke, terjemahan dan romanisasi di bawah aslinya, dan progress — tanpa membuka aplikasi.',ja:'画面が点くと、アンビエントが全画面アートワークとカラオケ歌詞、原文下の翻訳・ローマ字、プログレスを表示します。アプリを開く必要はありません。'},
      {en:['It runs through a high-importance notification channel with a full-screen intent — allow notifications and full-screen display for LilyBloom, or ambient cannot appear.','Unlocking returns you to wherever you were, not into LilyBloom home.'],
       id:['Dia jalan lewat channel notifikasi importance tinggi dengan full-screen intent — izinkan notifikasi dan tampilan fullscreen untuk LilyBloom, atau ambient tidak bisa muncul.','Unlock mengembalikanmu ke tempat sebelumnya, bukan ke home LilyBloom.'],
       ja:['高重要度の通知チャンネルとフルスクリーンインテントで動作します。LilyBloomの通知と全画面表示を許可しないと表示されません。','ロック解除後は元の場所に戻り、LilyBloomのホームには入りません。']}),
    S({en:'Home-screen widget',id:'Widget home screen',ja:'ホーム画面ウィジェット'},
      {en:'A modern vinyl widget in 2×2, 4×2, 4×4, and 4×1. The vinyl stays still by design — no battery-hungry spinning — with artwork, lyric line, progress, favorite, transport, ambient, and equalizer shortcuts depending on size.',id:'Widget vinyl modern ukuran 2×2, 4×2, 4×4, dan 4×1. Vinyl-nya diam memang disengaja — tidak boros baterai berputar — dengan artwork, baris lirik, progress, favorit, transport, ambient, dan pintasan equalizer tergantung ukuran.',ja:'2×2、4×2、4×4、4×1のモダンなレコードウィジェット。レコードは意図的に静止し、バッテリーを食いません。サイズに応じてアートワーク、歌詞行、プログレス、お気に入り、操作、アンビエント、イコライザーへのショートカット付き。'},
      {en:['Add it from your launcher widget picker, then resize — navigation buttons stay inside the widget at every size.'],
       id:['Tambahkan dari pemilih widget launcher, lalu resize — tombol navigasi tetap di dalam widget di semua ukuran.'],
       ja:['ランチャーのウィジェット選択から追加してリサイズ。どのサイズでもボタンはウィジェット内に収まります。']})
  ]
},
{
  id:'poster', img:'poster-studio', localized:'poster-studio', cap:{en:'Poster studio',id:'Studio poster',ja:'ポスタースタジオ'},
  title:{en:'Poster studio',id:'Studio poster',ja:'ポスタースタジオ'},
  intro:{en:'Turn a photo and up to five song cards into a shareable poster — image, video, GIF, or a real motion photo with sound.',id:'Ubah foto dan sampai lima kartu lagu jadi poster siap bagikan — gambar, video, GIF, atau motion photo beneran bersuara.',ja:'写真と最大5枚の曲カードを、共有できるポスターに。画像、動画、GIF、音付きの本物のモーションフォトまで。'},
  sections:[
    S({en:'Build the poster',id:'Susun posternya',ja:'ポスターを作る'},
      {en:'Open Poster from a song or the Library tile. Tabs along the bottom: Photo, Songs, Cards, Backdrop, Effects. Music pauses while you edit and resumes when you leave.',id:'Buka Poster dari lagu atau tile Library. Tab di bawah: Foto, Lagu, Kartu, Latar, Efek. Musik jeda selama mengedit dan lanjut saat keluar.',ja:'曲またはライブラリのタイルからポスターを開きます。下部タブは写真、曲、カード、背景、効果。編集中は音楽が止まり、離れると再開します。'},
      {en:['Pick up to **5 song cards** from liked songs or playlists; arrange them with presets like Ring, or move, resize, tilt, and angle each card in 3D by hand.','**Split layer** separates your photo into background and subject, so a card can sit behind the person and in front of the background — or remove/restore the background and use a custom one. The subject-in-front merge is an option, never forced.','Backgrounds: automatic blur from artwork, sharp artwork, monochrome, presets, or your own photo at original resolution.','Card effects include liquid glass, looping shine, and glossy bubble; apply to all cards or per card.'],
       id:['Pilih sampai **5 kartu lagu** dari lagu disukai atau playlist; susun dengan preset seperti Ring, atau geser, resize, miringkan, dan atur sudut 3D tiap kartu manual.','**Pisah layer** memisahkan foto jadi background dan subjek, jadi kartu bisa di belakang orang dan di depan background — atau hapus/kembalikan background dan pakai background sendiri. Gabungan subjek di depan itu pilihan, tidak pernah dipaksa.','Latar: blur otomatis dari artwork, artwork tajam, monokrom, preset, atau fotomu sendiri resolusi asli.','Efek kartu termasuk liquid glass, kilau berputar, dan bubble glossy; terapkan ke semua kartu atau per kartu.'],
       ja:['いいねした曲やプレイリストから**最大5枚の曲カード**を選択。Ringなどのプリセットで並べるか、手で移動・リサイズ・傾斜・3D角度を調整。','**レイヤー分割**で写真を背景と被写体に分け、カードを人物の後ろ・背景の前に置けます。背景の削除/復元やカスタム背景も可能。被写体を前に重ねるのは任意で、強制されません。','背景: アートワークの自動ぼかし、シャープなアートワーク、モノクロ、プリセット、または自分の写真（原寸）。','カード効果はリキッドグラス、ループする輝き、光沢バブル。全カード一括も個別も可能。']}),
    S({en:'Export',id:'Ekspor',ja:'書き出し'},
      {en:'Tap the check at the top right for format, duration, frame rate, quality, and size estimate — the estimate matches the real file closely.',id:'Ketuk centang kanan atas untuk format, durasi, frame rate, kualitas, dan estimasi ukuran — estimasinya dekat dengan file aslinya.',ja:'右上のチェックから形式、長さ、フレームレート、画質、サイズ見積もりを設定。見積もりは実ファイルにかなり近いです。'},
      {en:['**Image** — a still poster.','**Video** — with the song sound you pick and preview, starting where you set it; Best Part can jump to the chorus.','**GIF** — silent, adaptive palette with dithering so gradients stay smooth.','**Motion photo** — official format: a JPEG with an MP4 and metadata inside, moves with sound in Google Photos, shows as a still in galleries that do not support it.','Durations 10/15/30 seconds or custom, 60/90/120 fps options, ratios including 9:16 for stories and shorts.','The LilyBloom Music watermark is always on — it is how people find the app — and its position can be moved among six template spots.'],
       id:['**Gambar** — poster diam.','**Video** — dengan suara lagu yang kamu pilih dan preview, mulai dari titik yang kamu atur; Best Part bisa lompat ke chorus.','**GIF** — tanpa suara, palet adaptif dengan dithering biar gradasi tetap halus.','**Motion photo** — format resmi: JPEG berisi MP4 dan metadata, bergerak bersuara di Google Photos, diam di galeri yang tidak mendukung.','Durasi 10/15/30 detik atau custom, pilihan 60/90/120 fps, rasio termasuk 9:16 buat story dan shorts.','Watermark LilyBloom Music selalu nyala — dari situlah orang menemukan aplikasinya — dan posisinya bisa dipindah di enam titik template.'],
       ja:['**画像** — 静止ポスター。','**動画** — 選んでプレビューした曲の音付き。開始位置も設定可能、Best Partでサビへ。','**GIF** — 無音。適応パレットとディザリングでグラデーションを滑らかに。','**モーションフォト** — 公式形式。MP4とメタデータ入りのJPEGで、Googleフォトでは音付きで動き、非対応ギャラリーでは静止画。','長さは10/15/30秒またはカスタム、60/90/120fps、ストーリー向け9:16など比率も選択可能。','LilyBloom Musicのウォーターマークは常に表示されます。アプリを見つけてもらうためで、位置は6つのテンプレートから選べます。']})
  ]
},
{
  id:'lyric-video', img:'lyric-video-code', localized:'lyric-video-code', cap:{en:'Lyric video · Code',id:'Video lirik · Code',ja:'歌詞動画 · Code'},
  title:{en:'Lyric video studio',id:'Studio video lirik',ja:'歌詞動画スタジオ'},
  intro:{en:'One song, the lines you choose, rendered as a vertical lyric video — including the Code style that types your lyrics like a program.',id:'Satu lagu, baris yang kamu pilih, dirender jadi video lirik vertikal — termasuk gaya Code yang mengetik lirikmu seperti program.',ja:'1曲、選んだ行を縦型の歌詞動画に。歌詞をプログラムのようにタイプするCodeスタイルも。'},
  sections:[
    S({en:'Styles: Focus, Lyrics, Card, Code',id:'Gaya: Fokus, Lirik, Kartu, Code',ja:'スタイル: フォーカス・歌詞・カード・Code'},
      {en:'Tabs: Lyrics, Card, Backdrop, Effects, Export. Pick the lines, and the song audio always syncs to the selected lyrics — no selection, no sound. Entering the studio resets to Default style with sliders at zero, so every video starts clean.',id:'Tab: Lirik, Kartu, Latar, Efek, Ekspor. Pilih barisnya, dan audio lagu selalu sinkron ke lirik terpilih — tanpa pilihan, tanpa suara. Masuk studio mereset ke gaya Default dengan slider nol, jadi tiap video mulai bersih.',ja:'タブは歌詞、カード、背景、効果、書き出し。行を選ぶと曲の音声が選択した歌詞に同期します。選択なしでは無音。スタジオに入るとDefaultスタイル・スライダー0にリセットされ、毎回クリーンに始まります。'},
      {en:['**Card** — a huge fullscreen player card: artwork, title, artist, running lyrics inside, liquid-glass surroundings. Lyrics never leak outside the card.','Backgrounds start from sharp high-resolution artwork, then blur or monochrome is applied — never a blurry source.'],
       id:['**Kartu** — kartu player fullscreen raksasa: artwork, judul, artis, lirik berjalan di dalam, sekelilingnya liquid glass. Lirik tidak pernah bocor keluar kartu.','Latar mulai dari artwork tajam resolusi tinggi, baru blur atau monokrom diterapkan — bukan sumber buram.'],
       ja:['**カード** — 全画面の大きなプレイヤーカード。アートワーク、タイトル、アーティスト、流れる歌詞が中に入り、周囲はリキッドグラス。歌詞がカードの外に漏れることはありません。','背景は高解像度のシャープなアートワークから作り、ぼかしやモノクロを適用します。ぼやけた素材は使いません。']}),
    S({en:'Code style',id:'Gaya Code',ja:'Codeスタイル'},
      {en:'Your lyrics become source code, typed live with a cursor, autocomplete popup, and the active line highlighted while past lines dim and blur. Future lines do not exist yet — they are typed when their moment comes.',id:'Lirikmu jadi source code, diketik langsung dengan kursor, popup autocomplete, dan baris aktif tersorot sementara baris lewat meredup dan blur. Baris masa depan belum ada — diketik saat waktunya tiba.',ja:'歌詞がソースコードになり、カーソルとオートコンプリート付きでライブタイプされます。現在の行がハイライトされ、過去の行は暗くぼけます。未来の行はまだ存在せず、その瞬間にタイプされます。'},
      {en:['Languages: **JavaScript, Python, CSS, Rust** — real syntax differences, nested structure with progressive indentation, strings that connect line to line, and **TypeScript** identifiers woven in.','A transparent glass header sits inside the frame with rounded-square artwork, title, and artist; the code fills the screen edge to edge over your chosen background.','Cameras: **Flexible** (moves and zooms in every direction, even flips in 3D without flipping the text), **Horizontal**, **Zoom focus**, and **Cinematic**.','If the song starts with an empty intro, the opening syntax types during the gap and lands exactly on the first lyric.'],
       id:['Bahasa: **JavaScript, Python, CSS, Rust** — beda sintaks beneran, struktur bersarang dengan indentasi progresif, string yang menyambung antarbaris, dan identifier **TypeScript** terselip.','Header kaca transparan di dalam frame dengan artwork kotak membulat, judul, dan artis; code memenuhi layar tepi ke tepi di atas latar pilihanmu.','Kamera: **Fleksibel** (bergerak dan zoom ke segala arah, bahkan flip 3D tanpa membalik teks), **Horizontal**, **Zoom fokus**, dan **Sinematik**.','Kalau lagu mulai dengan intro kosong, sintaks pembuka diketik selama jeda dan mendarat tepat di lirik pertama.'],
       ja:['言語は**JavaScript、Python、CSS、Rust**。実際の構文の違い、段階的インデントのネスト構造、行をまたぐ文字列、**TypeScript**の識別子も織り込まれます。','透明なガラスヘッダーがフレーム内にあり、角丸四角のアートワーク、タイトル、アーティストを表示。コードは選んだ背景の上に画面いっぱいに広がります。','カメラは**フレキシブル**（全方向移動・ズーム、テキストを反転させない3Dフリップも）、**水平**、**ズームフォーカス**、**シネマティック**。','イントロが空の場合、冒頭の構文がその間にタイプされ、最初の歌詞にぴったり着地します。']}),
    S({en:'Export quality',id:'Kualitas ekspor',ja:'書き出し品質'},
      {en:'1080p at 60 fps exports at about 6 Mbps — sharp, and roughly half the size of an uncompressed-feeling export. A 30-second video lands near 23 MB. Lower the frame rate or resolution for smaller files.',id:'1080p 60 fps diekspor sekitar 6 Mbps — tajam, dan kira-kira separuh ukuran ekspor yang terasa tanpa kompresi. Video 30 detik sekitar 23 MB. Turunkan frame rate atau resolusi buat file lebih kecil.',ja:'1080p・60fpsは約6Mbpsで書き出されます。シャープで、無圧縮感のある書き出しの約半分のサイズ。30秒動画で約23MB。小さくしたい場合はフレームレートや解像度を下げてください。'},
      {en:['On weak phones the Code preview can lag while editing — the exported video itself is rendered frame by frame and stays smooth and on time.'],
       id:['Di HP lemah preview Code bisa lag saat mengedit — video hasil ekspornya dirender frame demi frame dan tetap mulus tepat waktu.'],
       ja:['弱いスマホでは編集中のCodeプレビューが重い場合があります。書き出された動画自体はフレームごとにレンダリングされ、滑らかで正確です。']})
  ]
},
{
  id:'library', img:'feature-library', cap:{en:'Library',id:'Library',ja:'ライブラリ'},
  title:{en:'Library, playlists, Spotify import, Canvas',id:'Library, playlist, impor Spotify, Canvas',ja:'ライブラリ・プレイリスト・Spotifyインポート・Canvas'},
  intro:{en:'Your collection, in bloom — liked songs, playlists, downloads, local files, listening stats, and imports that match themselves to playable songs.',id:'Koleksimu, in bloom — lagu disukai, playlist, unduhan, file lokal, statistik dengar, dan impor yang mencocokkan dirinya ke lagu yang bisa diputar.',ja:'あなたのコレクションを、in bloomに。いいね、プレイリスト、ダウンロード、ローカルファイル、再生統計、そして再生可能な曲へ自動でマッチするインポート。'},
  sections:[
    S({en:'Library basics',id:'Dasar Library',ja:'ライブラリの基本'},
      {en:'Playlists, downloads, and cached songs are counted at the top; listening experience cards show minutes listened and top songs; local music plays files from your phone.',id:'Playlist, unduhan, dan lagu cache dihitung di atas; kartu pengalaman dengar menunjukkan menit mendengarkan dan lagu teratas; musik lokal memutar file dari HP kamu.',ja:'上部にプレイリスト、ダウンロード、キャッシュ曲数。リスニングカードには再生時間とトップ曲。ローカル音楽は端末のファイルを再生します。'},
      {en:['Downloads and the song cache keep music playing offline.','A 256 MB prefetch cache quietly prepares artwork and lyrics for the previous and next songs, so skipping feels instant. Songs already in the cache are not stored twice.','Thumbnails retry automatically when the network drops them.'],
       id:['Unduhan dan cache lagu membuat musik tetap jalan offline.','Cache prefetch 256 MB diam-diam menyiapkan artwork dan lirik lagu sebelum dan sesudahnya, jadi skip terasa instan. Lagu yang sudah di cache tidak disimpan dua kali.','Thumbnail mencoba lagi otomatis saat jaringan menjatuhkannya.'],
       ja:['ダウンロードと曲キャッシュでオフライン再生ができます。','256MBのプリフェッチキャッシュが前後の曲のアートワークと歌詞を静かに準備し、スキップが瞬時に感じられます。キャッシュ済みの曲は二重保存されません。','サムネイルはネットワークで落ちても自動で再試行します。']}),
    S({en:'Spotify playlist import',id:'Impor playlist Spotify',ja:'Spotifyプレイリストのインポート'},
      {en:'Import a Spotify playlist and LilyBloom automatically matches each track to the same song on YouTube Music, so the imported playlist actually plays here. Spotify is an import source only — LilyBloom does not stream from Spotify.',id:'Impor playlist Spotify dan LilyBloom otomatis mencocokkan tiap trek ke lagu yang sama di YouTube Music, jadi playlist impornya benar-benar bisa diputar di sini. Spotify hanya sumber impor — LilyBloom tidak streaming dari Spotify.',ja:'Spotifyプレイリストをインポートすると、各トラックがYouTube Musicの同じ曲に自動マッチし、そのまま再生できます。Spotifyはインポート元のみで、LilyBloomはSpotifyからストリーミングしません。'},
      {en:['Imported songs can show **Spotify Canvas** — the looping vertical video — fullscreen in the player when a Canvas exists.'],
       id:['Lagu impor bisa menampilkan **Spotify Canvas** — video vertikal berputar — fullscreen di player kalau Canvas-nya ada.'],
       ja:['インポートした曲は、Canvasがあれば**Spotify Canvas**（ループする縦動画）をプレイヤーに全画面表示できます。']}),
    S({en:'Home, Explore, Radio, Search',id:'Home, Explore, Radio, Search',ja:'Home・Explore・Radio・Search'},
      {en:'Home greets you with your streak and recent listening; Explore and Radio surface new music; Search finds songs, albums, artists, and playlists across YouTube Music and your library.',id:'Home menyambutmu dengan streak dan dengaran terakhir; Explore dan Radio memunculkan musik baru; Search menemukan lagu, album, artis, dan playlist di YouTube Music dan library kamu.',ja:'Homeはストリークと最近の再生で迎えます。ExploreとRadioは新しい音楽を、SearchはYouTube Musicとライブラリから曲・アルバム・アーティスト・プレイリストを探します。'},
      {en:[] ,id:[],ja:[]})
  ]
},
{
  id:'audio', img:'feature-equalizer-widget', cap:{en:'Equalizer',id:'Equalizer',ja:'イコライザー'},
  title:{en:'Equalizer, audio, recognize',id:'Equalizer, audio, kenali lagu',ja:'イコライザー・オーディオ・曲認識'},
  intro:{en:'Shape the sound honestly — no inflated “lossless streaming” claims, just real controls and real format information.',id:'Bentuk suaranya dengan jujur — tanpa klaim “streaming lossless” yang dibesar-besarkan, hanya kontrol beneran dan info format beneran.',ja:'音を正直に整えます。「ロスレスストリーミング」のような誇張はなし。本物のコントロールと本物のフォーマット情報だけ。'},
  sections:[
    S({en:'Equalizer: Dynamic, Manual, Tone',id:'Equalizer: Dynamic, Manual, Tone',ja:'イコライザー: Dynamic・Manual・Tone'},
      {en:'Manual gives you seven bands with presets. Dynamic adapts. Tone goes further:',id:'Manual memberi tujuh band dengan preset. Dynamic beradaptasi. Tone melangkah lebih jauh:',ja:'Manualは7バンドとプリセット。Dynamicは適応します。Toneはさらに先へ:'},
      {en:['**Tempo and pitch** sliders in percent — speed a song up or slow it down, shift its pitch.','**Sample rate and balance** knobs for output tuning and left-right balance.','Sliders are liquid-bubble style in both themes: light mode sliders are neutral black and white, same design as dark, no green.'],
       id:['Slider **tempo dan pitch** dalam persen — percepat atau perlambat lagu, geser pitch-nya.','Knob **sample rate dan balance** buat tuning output dan keseimbangan kiri-kanan.','Slider gaya liquid bubble di dua tema: slider mode terang netral hitam putih, desain sama kayak gelap, tanpa hijau.'],
       ja:['**テンポとピッチ**の％スライダー。曲を速く／遅くしたり、ピッチをずらしたり。','**サンプルレートとバランス**のノブで出力調整と左右バランス。','スライダーは両テーマでリキッドバブル式。ライトモードもダークと同じ中立な白黒デザインで、緑はありません。']}),
    S({en:'Honest audio information',id:'Info audio yang jujur',ja:'正直なオーディオ情報'},
      {en:'The audiophile panel shows the actual format, bitrate, and sample rate of what is playing, straight from the stream or file. Streaming quality is whatever the source provides — LilyBloom will not relabel it as something it is not.',id:'Panel audiophile menunjukkan format, bitrate, dan sample rate sebenarnya dari yang sedang diputar, langsung dari stream atau file. Kualitas streaming adalah apa yang sumber sediakan — LilyBloom tidak akan melabelinya jadi sesuatu yang bukan.',ja:'オーディオファイルパネルは、再生中の実際のフォーマット、ビットレート、サンプルレートをストリームやファイルからそのまま表示します。ストリーミング品質はソース次第で、LilyBloomが偽って表示することはありません。'},
      {en:[],id:[],ja:[]}),
    S({en:'Recognize song',id:'Kenali lagu',ja:'曲を認識'},
      {en:'Hear a song somewhere? Recognize listens through the microphone for a few seconds and identifies it, then offers to play, like, or add it. The microphone is used only while recognizing.',id:'Dengar lagu di suatu tempat? Kenali lagu mendengarkan lewat mikrofon beberapa detik dan mengidentifikasinya, lalu menawarkan putar, suka, atau tambah. Mikrofon hanya dipakai selama mengenali.',ja:'どこかで曲を聞いたら、曲認識がマイクで数秒聞いて特定し、再生・いいね・追加を提案します。マイクは認識中だけ使われます。'},
      {en:[],id:[],ja:[]})
  ]
},
{
  id:'appearance', img:'open-source-about-settings', cap:{en:'About and settings',id:'Tentang dan pengaturan',ja:'概要と設定'},
  title:{en:'Appearance, profile, streak, custom identity',id:'Penampilan, profil, streak, identitas custom',ja:'外観・プロフィール・ストリーク・カスタム表示'},
  intro:{en:'Make LilyBloom look like yours — themes, icons, your name on the home screen, and a streak that grows with your listening.',id:'Buat LilyBloom terlihat punyamu — tema, ikon, namamu di home screen, dan streak yang tumbuh bersama dengaranmu.',ja:'LilyBloomを自分らしく。テーマ、アイコン、ホーム画面の名前、そして再生と一緒に育つストリーク。'},
  sections:[
    S({en:'Themes and languages',id:'Tema dan bahasa',ja:'テーマと言語'},
      {en:'Light mode, AMOLED dark mode, and system-following. The splash screen, slogan “Your sound in bloom”, and neutral monochrome design carry through the whole app; color comes from your music.',id:'Mode terang, mode gelap AMOLED, dan mengikuti sistem. Splash screen, slogan “Your sound in bloom”, dan desain monokrom netral mengalir di seluruh aplikasi; warna datang dari musikmu.',ja:'ライトモード、AMOLEDダークモード、システム連動。スプラッシュ、スローガン「Your sound in bloom」、中立なモノクロデザインがアプリ全体を通ります。色は音楽から来ます。'},
      {en:['Many interface languages are built in.','20 built-in app icons to choose from, plus your own custom icon below.'],
       id:['Banyak bahasa antarmuka bawaan.','20 ikon aplikasi bawaan untuk dipilih, plus ikon custom kamu sendiri di bawah.'],
       ja:['多くのインターフェース言語を内蔵。','内蔵アプリアイコン20種に加え、下記のカスタムアイコンも。']}),
    S({en:'Custom name and icon',id:'Nama dan ikon custom',ja:'カスタム名とアイコン'},
      {en:'In Settings, set a custom app name and pick or upload a custom icon. Android applies this as a pinned shortcut on your home screen — the original LilyBloom entry stays in the app drawer, because Android does not let apps rename their real launcher entry. That is an Android limit, not a bug.',id:'Di Pengaturan, atur nama aplikasi custom dan pilih atau unggah ikon custom. Android menerapkannya sebagai pintasan tersemat di home screen — entri LilyBloom asli tetap di app drawer, karena Android tidak mengizinkan aplikasi mengganti nama entri launcher aslinya. Itu batas Android, bukan bug.',ja:'設定でカスタムアプリ名とアイコンを設定できます。Androidではホーム画面へのピン留めショートカットとして適用され、元のLilyBloomはアプリドロワーに残ります。Androidが本物のランチャー項目の改名を許さないためで、バグではありません。'},
      {en:[],id:[],ja:[]}),
    S({en:'Profile and listening streak',id:'Profil dan streak dengar',ja:'プロフィールとリスニングストリーク'},
      {en:'Your profile gathers listening minutes, top songs, member-since, and a daily streak with 9 levels to grow through. Grammar is honest too: “1 day in a row”, then “2 days in a row”.',id:'Profilmu mengumpulkan menit mendengarkan, lagu teratas, member sejak, dan streak harian dengan 9 level untuk ditumbuhi. Tata bahasanya juga jujur: “1 day in a row”, lalu “2 days in a row”.',ja:'プロフィールには再生時間、トップ曲、登録日、そして9段階で育つ毎日のストリークが集まります。文法も正直に「1 day in a row」から「2 days in a row」へ。'},
      {en:[],id:[],ja:[]})
  ]
},
{
  id:'troubleshoot', img:null,
  title:{en:'Troubleshooting',id:'Troubleshoot',ja:'トラブルシューティング'},
  intro:{en:'The fixes that solve almost everything, in the order to try them.',id:'Solusi yang menyelesaikan hampir semuanya, dalam urutan mencobanya.',ja:'ほぼ全てを解決する対処法を、試す順番に。'},
  sections:[
    S({en:'Install blocked by Play Protect',id:'Install diblokir Play Protect',ja:'Play Protectにインストールをブロックされる'},
      {en:'A scan during install is normal. A hard block with no “install anyway” means an old build that declared Accessibility or a notification listener. The current release declares neither and installs clean with Play Protect on — download it fresh from the official GitHub Release and uninstall the old build first if it refuses to update.',id:'Pindaian saat install itu normal. Blokir keras tanpa “tetap install” berarti build lama yang mendeklarasikan Accessibility atau notification listener. Rilis sekarang tidak mendeklarasikan keduanya dan install bersih dengan Play Protect nyala — unduh baru dari GitHub Release resmi dan uninstall build lama dulu kalau menolak update.',ja:'インストール時のスキャンは正常です。「それでもインストール」なしの完全ブロックは、Accessibilityや通知リスナーを宣言した古いビルドの印です。現在のリリースはどちらも宣言せず、Play Protect有効でもクリーンにインストールできます。公式GitHub Releaseから新しくダウンロードし、更新できない場合は古いビルドを先にアンインストールしてください。'},
      {en:[],id:[],ja:[]}),
    S({en:'Floating Lyrics or Dynamic Island does not appear',id:'Floating Lyrics atau Dynamic Island tidak muncul',ja:'フローティング歌詞やDynamic Islandが出ない'},
      {en:'Both need the “display over other apps” permission, and their toggle turned on in Settings. If the island capsule shows but cannot be touched, recalibrate its position — a capsule parked half off-screen or under the status bar swallows touches. The expanded card always opens below the status bar; if yours touches the top, update the app.',id:'Keduanya butuh izin “tampil di atas aplikasi lain”, dan toggle-nya dinyalakan di Pengaturan. Kalau kapsul island tampil tapi tidak bisa disentuh, kalibrasi ulang posisinya — kapsul yang parkir separuh keluar layar atau di bawah status bar menelan sentuhan. Kartu terbuka selalu membuka di bawah status bar; kalau punyamu menyentuh atas, update aplikasinya.',ja:'どちらも「他のアプリの上に表示」権限と、設定でのトグルONが必要です。カプセルが見えるのに触れない場合は位置を再調整してください。画面外やステータスバー下に半分隠れたカプセルはタッチを吸います。展開カードは常にステータスバーの下に開きます。上に触れる場合はアプリを更新してください。'},
      {en:['System notification icons above the mini capsule are an Android layer limit, explained in the Dynamic Island section — not something a setting can remove.'],
       id:['Ikon notifikasi sistem di atas mini capsule adalah batas layer Android, dijelaskan di bagian Dynamic Island — bukan sesuatu yang bisa dihapus pengaturan.'],
       ja:['ミニカプセルの上のシステム通知アイコンはAndroidのレイヤー制限です。Dynamic Islandの節で説明したとおり、設定では消せません。']}),
    S({en:'Ambient does not show on the lock screen',id:'Ambient tidak tampil di lock screen',ja:'ロック画面にアンビエントが出ない'},
      {en:'Ambient needs notifications allowed, its channel at high importance, and full-screen display permission. If the channel was set to silent or low, Android will not wake the screen for it — raise the channel importance in system notification settings for LilyBloom.',id:'Ambient butuh notifikasi diizinkan, channel-nya importance tinggi, dan izin tampilan fullscreen. Kalau channel diatur senyap atau rendah, Android tidak akan membangunkan layar untuknya — naikkan importance channel di pengaturan notifikasi sistem untuk LilyBloom.',ja:'アンビエントには通知許可、チャンネルの高重要度、全画面表示権限が必要です。チャンネルが無音や低に設定されているとAndroidは画面を起こしません。システムの通知設定でLilyBloomのチャンネル重要度を上げてください。'},
      {en:[],id:[],ja:[]}),
    S({en:'Lyrics are wrong, late, or missing',id:'Lirik salah, telat, atau kosong',ja:'歌詞が違う・遅れる・ない'},
      {en:'Switch the lyrics provider in the player — sources differ per song, and the choice sticks to that song. Check your connection for missing lyrics; cached songs keep their lyrics offline. In Floating Lyrics, timing follows the same source as the player, so fix it once in the player.',id:'Ganti provider lirik di player — sumber berbeda per lagu, dan pilihan menempel ke lagu itu. Cek koneksi untuk lirik kosong; lagu cache menyimpan liriknya offline. Di Floating Lyrics, timing mengikuti sumber yang sama dengan player, jadi perbaiki sekali di player.',ja:'プレイヤーで歌詞プロバイダーを切り替えてください。ソースは曲ごとに違い、選択はその曲に保存されます。歌詞がない場合は接続を確認。キャッシュ曲はオフラインでも歌詞を保持します。フローティング歌詞のタイミングはプレイヤーと同じソースなので、プレイヤーで一度直せば済みます。'},
      {en:[],id:[],ja:[]}),
    S({en:'Exports are huge or the preview lags',id:'Ekspor raksasa atau preview lag',ja:'書き出しが巨大・プレビューが重い'},
      {en:'Lyric-video export already uses about 6 Mbps at 1080p60. For smaller files lower frame rate first (30 fps), then resolution. GIFs are always heavier than video for the same length — shorten them. Code preview lag on weak phones does not affect the exported file, which is rendered frame by frame.',id:'Ekspor video lirik sudah memakai sekitar 6 Mbps di 1080p60. Buat file lebih kecil turunkan frame rate dulu (30 fps), baru resolusi. GIF selalu lebih berat dari video untuk durasi sama — pendekkan. Lag preview Code di HP lemah tidak memengaruhi file ekspor, yang dirender frame demi frame.',ja:'歌詞動画の書き出しは1080p60で約6Mbpsです。小さくするにはまずフレームレート（30fps）、次に解像度を下げてください。GIFは同じ長さの動画より常に重いので短く。弱いスマホでのCodeプレビューの重さは、フレームごとにレンダリングされる書き出しファイルには影響しません。'},
      {en:[],id:[],ja:[]}),
    S({en:'Wrong APK architecture',id:'Arsitektur APK salah',ja:'APKのアーキテクチャが違う'},
      {en:'“App not installed” or an immediate crash on open usually means the wrong architecture. Install the 64-bit build, or Universal if unsure, over the top — data is kept when the signature matches.',id:'“Aplikasi tidak terinstall” atau langsung crash saat dibuka biasanya berarti arsitektur salah. Install build 64-bit, atau Universal kalau ragu, menimpa yang ada — data tetap kalau signature cocok.',ja:'「アプリがインストールされていません」や起動直後のクラッシュは、たいていアーキテクチャ違いです。64ビット版、迷ったらUniversalを上書きインストールしてください。署名が一致すればデータは残ります。'},
      {en:[],id:[],ja:[]})
  ]
},
{
  id:'faq', img:null,
  title:{en:'FAQ, privacy, license, credits',id:'FAQ, privasi, lisensi, kredit',ja:'FAQ・プライバシー・ライセンス・クレジット'},
  intro:{en:'The short answers, and how to reach a human when they are not enough.',id:'Jawaban singkatnya, dan cara menghubungi manusia kalau belum cukup.',ja:'短い答えと、それで足りないときに人へ届く方法。'},
  sections:[
    S({en:'Frequently asked',id:'Sering ditanyakan',ja:'よくある質問'},
      {en:'',id:'',ja:''},
      {en:['**Is it free?** Yes — free and open source, no ads, no paywall, no gated features.','**Why is it not on the Play Store?** Direct GitHub releases keep updates fast and the app exactly as built.','**Does it need an account?** Only your YouTube Music sign-in for streaming. Local files and downloads work without one.','**Can it play Spotify?** No. Spotify playlists can be imported and matched to YouTube Music; playback is YouTube Music, downloads, cache, and local files.','**iPhone or desktop?** Android only.'],
       id:['**Gratis?** Ya — gratis dan open source, tanpa iklan, tanpa paywall, tanpa fitur terkunci.','**Kenapa tidak di Play Store?** Rilis GitHub langsung membuat update cepat dan aplikasi persis seperti dibangun.','**Butuh akun?** Hanya masuk YouTube Music untuk streaming. File lokal dan unduhan jalan tanpanya.','**Bisa putar Spotify?** Tidak. Playlist Spotify bisa diimpor dan dicocokkan ke YouTube Music; pemutaran dari YouTube Music, unduhan, cache, dan file lokal.','**iPhone atau desktop?** Khusus Android.'],
       ja:['**無料ですか？** はい。無料でオープンソース、広告も課金も機能制限もありません。','**なぜPlay Storeにないのですか？** GitHub直接リリースで更新が速く、ビルドそのままを届けられるためです。','**アカウントは必要ですか？** ストリーミング用のYouTube Musicログインだけです。ローカルファイルとダウンロードはなしでも使えます。','**Spotifyを再生できますか？** いいえ。SpotifyプレイリストはインポートしてYouTube Musicにマッチできます。再生はYouTube Music、ダウンロード、キャッシュ、ローカルファイルです。','**iPhoneやデスクトップは？** Android専用です。']}),
    S({en:'Privacy',id:'Privasi',ja:'プライバシー'},
      {en:'LilyBloom has no analytics account of its own and does not sell data. Streaming, sign-in, lyrics, and recognition talk to their respective services only to do their job. The microphone listens only during Recognize, and overlays draw only while their features are on.',id:'LilyBloom tidak punya akun analitik sendiri dan tidak menjual data. Streaming, masuk, lirik, dan pengenalan berbicara ke layanan masing-masing hanya untuk menjalankan tugasnya. Mikrofon mendengarkan hanya selama Kenali lagu, dan overlay menggambar hanya saat fiturnya nyala.',ja:'LilyBloomには独自のアナリティクスアカウントがなく、データを販売しません。ストリーミング、ログイン、歌詞、認識は、それぞれの仕事のために各サービスと通信するだけです。マイクは認識中だけ、オーバーレイは機能ONの間だけ描画します。'},
      {en:[],id:[],ja:[]}),
    S({en:'License and credits',id:'Lisensi dan kredit',ja:'ライセンスとクレジット'},
      {en:'LilyBloom Music is an open-source fork in the BitChord and Mornye lineage, distributed under GPL-3.0 with upstream credit kept visible. Thank you to our tester, who tested on real devices, reported issues with care, and contributed ideas that helped shape the app.',id:'LilyBloom Music adalah fork open source dari garis BitChord dan Mornye, didistribusikan di bawah GPL-3.0 dengan kredit upstream tetap terlihat. Terima kasih kepada tester kami, yang menguji di perangkat nyata, melaporkan kendala dengan teliti, dan memberikan ide yang membantu membentuk aplikasi ini.',ja:'LilyBloom MusicはBitChordとMornyeの系譜のオープンソースフォークで、GPL-3.0で配布され、上流クレジットを明記しています。実機でテストし、丁寧に問題を報告し、アプリを形作るアイデアをくれたテスターに感謝します。'},
      {en:[],id:[],ja:[]}),
    S({en:'Report a bug or request a feature',id:'Lapor bug atau minta fitur',ja:'バグ報告・機能リクエスト'},
      {en:'Open an issue on GitHub with your phone model, Android version, LilyBloom version, and the steps that trigger the problem. A screen recording of the exact moment helps more than a paragraph. Feature requests are welcome — they join a backlog and ship when they are ready, not on a promised date.',id:'Buka issue di GitHub dengan model HP, versi Android, versi LilyBloom, dan langkah yang memicu masalah. Rekaman layar momen persisnya lebih membantu daripada satu paragraf. Permintaan fitur diterima — masuk backlog dan rilis saat siap, bukan di tanggal yang dijanjikan.',ja:'GitHubでIssueを開き、スマホの機種、Androidバージョン、LilyBloomバージョン、再現手順を書いてください。その瞬間の画面録画は文章より役立ちます。機能リクエストも歓迎します。バックログに入り、準備ができたら出荷されます。約束した日付ではありません。'},
      {en:[],id:[],ja:[]})
  ]
}
];

let language = root.dataset.language || 'en';
let query = '';

const esc = (s) => s.replace(/[&<>"]/g, (c) => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));
const rich = (s) => esc(s).replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
const t = (obj) => (typeof obj === 'string' ? obj : (obj[language] || obj.en || ''));

function phoneFigure(ch) {
  if (!ch.img) return '';
  const cap = t(ch.cap || {});
  if (ch.localized) {
    return `<figure class="phone"><div class="phone-frame"><div class="phone-screen">
      <img class="screenshot-light" src="/showcase/${ch.localized}-${language}-light.webp" alt="${esc(cap)}" loading="lazy" decoding="async" />
      <img class="screenshot-dark" src="/showcase/${ch.localized}-${language}-dark.webp" alt="${esc(cap)}" loading="lazy" decoding="async" />
    </div></div><figcaption>${esc(cap)}</figcaption></figure>`;
  }
  return `<figure class="phone"><div class="phone-frame"><div class="phone-screen">
    <img class="screenshot-light" src="/showcase/${ch.img}-light.webp" alt="${esc(cap)}" loading="lazy" decoding="async" />
    <img class="screenshot-dark" src="/showcase/${ch.img}-dark.webp" alt="${esc(cap)}" loading="lazy" decoding="async" />
  </div></div><figcaption>${esc(cap)}</figcaption></figure>`;
}

function sectionText(sec) {
  return [t(sec.h), t(sec.b), ...(sec.items[language] || sec.items.en || [])].join(' ').toLowerCase();
}

function render() {
  const ui = UI[language];
  document.querySelectorAll('[data-ui]').forEach((el) => { el.textContent = ui[el.dataset.ui] || el.textContent; });
  const search = document.querySelector('[data-search]');
  search.placeholder = ui.search;
  search.setAttribute('aria-label', ui.search);
  document.title = language === 'id' ? 'Wiki — LilyBloom Music' : language === 'ja' ? 'Wiki — LilyBloom Music' : 'Wiki — LilyBloom Music';

  const tocHtml = CHAPTERS.map((ch, i) =>
    `<a href="#${ch.id}" data-toc-link="${ch.id}">${String(i + 1).padStart(2, '0')} · ${esc(t(ch.title))}</a>`).join('');
  document.querySelector('[data-toc]').innerHTML = tocHtml;
  document.querySelector('[data-toc-mobile]').innerHTML = tocHtml;

  let matchCount = 0;
  const html = CHAPTERS.map((ch, i) => {
    const sections = ch.sections.map((sec) => {
      const visible = !query || sectionText(sec).includes(query) || t(ch.title).toLowerCase().includes(query);
      if (visible && query) matchCount += 1;
      const items = (sec.items[language] || sec.items.en || []).map((item) => `<li>${rich(item)}</li>`).join('');
      return `<section class="wiki-section" ${visible ? '' : 'hidden'}>
        <h3>${esc(t(sec.h))}</h3>
        ${t(sec.b) ? `<p>${rich(t(sec.b))}</p>` : ''}
        ${items ? `<ul>${items}</ul>` : ''}
      </section>`;
    }).join('');
    const anyVisible = !query || ch.sections.some((sec) => sectionText(sec).includes(query)) || t(ch.title).toLowerCase().includes(query);
    return `<section class="chapter" id="${ch.id}" ${anyVisible ? '' : 'hidden'}>
      <div class="chapter-head"><div>
        <span class="chapter-num">${String(i + 1).padStart(2, '0')}</span>
        <h2>${esc(t(ch.title))}</h2>
      </div><span class="badge badge-public">${esc(ui.badgePublic)}</span></div>
      <p class="chapter-intro">${rich(t(ch.intro))}</p>
      <div class="chapter-grid ${ch.img ? '' : 'no-phone'}">
        <div>${sections}</div>
        ${phoneFigure(ch)}
      </div>
    </section>`;
  }).join('');

  const content = document.querySelector('[data-content]');
  content.innerHTML = html + (query && matchCount === 0
    ? `<div class="no-results"><p>${esc(ui.noResults)}</p></div>` : '');
  document.querySelector('[data-search-status]').textContent = query ? ui.results(matchCount) : '';
  observeChapters();
}

let observer = null;
function observeChapters() {
  if (observer) observer.disconnect();
  observer = new IntersectionObserver((entries) => {
    entries.forEach((entry) => {
      if (entry.isIntersecting) {
        document.querySelectorAll('[data-toc-link]').forEach((a) =>
          a.classList.toggle('is-active', a.dataset.tocLink === entry.target.id));
      }
    });
  }, { rootMargin: '-20% 0px -70% 0px' });
  document.querySelectorAll('.chapter:not([hidden])').forEach((el) => observer.observe(el));
}

function resolveLanguage(mode) {
  if (mode !== 'auto') return mode;
  const preferred = navigator.languages?.length ? navigator.languages : [navigator.language || 'en'];
  for (const item of preferred) {
    const code = String(item).toLowerCase().split('-')[0];
    if (['id', 'en', 'ja'].includes(code)) return code;
  }
  return 'en';
}
function applyLanguage(mode, save = true) {
  language = resolveLanguage(mode);
  if (language === 'ja') loadJapaneseFonts();
  root.dataset.languageMode = mode;
  root.dataset.language = language;
  root.lang = language;
  document.querySelectorAll('[data-language-select]').forEach((select) => { select.value = mode; });
  if (save) { try { localStorage.setItem('lilybloom-language', mode); } catch {} }
  render();
}
function applyTheme(mode, save = true) {
  const theme = mode === 'system' ? (systemTheme.matches ? 'dark' : 'light') : mode;
  root.dataset.themeMode = mode;
  root.dataset.theme = theme;
  root.style.colorScheme = theme;
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', theme === 'dark' ? '#000000' : '#f7f7f5');
  document.querySelectorAll('[data-theme-option]').forEach((button) => {
    button.setAttribute('aria-pressed', String(button.dataset.themeOption === mode));
  });
  if (save) { try { localStorage.setItem('lilybloom-theme', mode); } catch {} }
}

applyTheme(root.dataset.themeMode || 'system', false);
applyLanguage(root.dataset.languageMode || 'auto', false);

document.querySelectorAll('[data-theme-option]').forEach((button) => {
  button.addEventListener('click', () => applyTheme(button.dataset.themeOption));
});
document.querySelectorAll('[data-language-select]').forEach((select) => {
  select.addEventListener('change', () => applyLanguage(select.value));
});
systemTheme.addEventListener('change', () => {
  if (root.dataset.themeMode === 'system') applyTheme('system', false);
});
document.querySelector('[data-search]').addEventListener('input', (event) => {
  query = event.target.value.trim().toLowerCase();
  render();
});
document.querySelector('[data-toc-mobile]').addEventListener('click', () => {
  document.querySelector('.mobile-toc').open = false;
});
