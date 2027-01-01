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
      {en:['**64-bit (arm64-v8a)**, recommended for almost every phone from the last decade.','**32-bit (armeabi-v7a)**, older or very low-end phones only.','**x86_64**, emulators and specific devices.','**Universal**, larger fallback that contains every architecture; use it if you are unsure.'],
       id:['**64-bit (arm64-v8a)**, disarankan untuk hampir semua HP sepuluh tahun terakhir.','**32-bit (armeabi-v7a)**, hanya HP lama atau sangat low-end.','**x86_64**, emulator dan perangkat tertentu.','**Universal**, fallback lebih besar berisi semua arsitektur; pakai ini kalau ragu.'],
       ja:['**64ビット (arm64-v8a)**, 過去10年のほぼ全てのスマホに推奨。','**32ビット (armeabi-v7a)**, 古い、または低スペック端末のみ。','**x86_64**, エミュレータや特定端末向け。','**Universal**, 全アーキテクチャ入りの大きなフォールバック。迷ったらこれを。']}),
    S({en:'Install it',id:'Install',ja:'インストール'},
      {en:'LilyBloom is not on the Play Store, so Android asks once whether your browser or file manager may install apps. That prompt is normal for direct APKs.',id:'LilyBloom tidak ada di Play Store, jadi Android bertanya sekali apakah browser atau file manager boleh menginstall aplikasi. Prompt itu normal untuk APK langsung.',ja:'LilyBloomはPlay Storeにないため、ブラウザやファイルマネージャーのインストール許可を一度だけ聞かれます。直接APKでは通常の表示です。'},
      {en:['Download the APK, open it, allow installs from that app if asked, then tap Install.','A Play Protect scan during install or update is normal, let it finish; it is a scan, not a block.','If Play Protect hard-blocks with no “install anyway” option, you have an old build. Download the current release instead.'],
       id:['Unduh APK, buka, izinkan install dari aplikasi itu kalau diminta, lalu ketuk Install.','Pindaian Play Protect saat install atau update itu normal, biarkan selesai; itu pindaian, bukan blokir.','Kalau Play Protect memblokir keras tanpa pilihan “tetap install”, itu build lama. Unduh rilis terbaru.'],
       ja:['APKをダウンロードして開き、求められたらそのアプリからのインストールを許可して「インストール」をタップ。','インストールや更新時のPlay Protectスキャンは正常です。終わるまで待ってください。ブロックではありません。','「それでもインストール」が出ずに完全ブロックされる場合は古いビルドです。最新リリースをダウンロードしてください。']}),
    S({en:'Permissions, honestly',id:'Izin, sejujurnya',ja:'権限について、正直に'},
      {en:'LilyBloom asks only for what a feature needs, when you turn that feature on.',id:'LilyBloom hanya meminta izin yang dibutuhkan fitur, saat fitur itu kamu nyalakan.',ja:'LilyBloomは機能を有効にしたときに、その機能に必要な権限だけを求めます。'},
      {en:['**Display over other apps (overlay)**, Floating Lyrics and Dynamic Island.','**Notifications / full-screen intent**, ambient lock-screen lyrics.','**Microphone**, only while Recognize song is listening.','**Install packages**, the built-in updater installing a new release.','**Local media**, playing music files stored on your phone.','No Accessibility service and no notification listener are used.'],
       id:['**Tampil di atas aplikasi lain (overlay)**, Floating Lyrics dan Dynamic Island.','**Notifikasi / full-screen intent**, lirik ambient di lock screen.','**Mikrofon**, hanya saat Kenali lagu mendengarkan.','**Install paket**, updater bawaan memasang rilis baru.','**Media lokal**, memutar file musik di HP kamu.','Tidak memakai Accessibility service dan tidak memakai notification listener.'],
       ja:['**他のアプリの上に表示（オーバーレイ）**, フローティング歌詞とDynamic Island。','**通知 / フルスクリーンインテント**, ロック画面のアンビエント歌詞。','**マイク**, 曲認識が聞いている間だけ。','**パッケージのインストール**, 内蔵アップデーター用。','**ローカルメディア**, 端末内の音楽ファイル再生用。','Accessibilityサービスも通知リスナーも使いません。']}),
    S({en:'Unlocking restricted settings',id:'Membuka kunci setelan terbatas',ja:'制限付き設定のロック解除'},
      {en:'Some permissions, like “display over other apps” for Floating Lyrics and Dynamic Island, may be greyed out and impossible to turn on. That is Android blocking restricted settings because LilyBloom was installed from an APK outside the Play Store. It is a normal Android protection for sideloaded apps, not a LilyBloom bug, and you only unlock it once per install.',id:'Beberapa izin, seperti “tampil di atas aplikasi lain” buat Floating Lyrics dan Dynamic Island, bisa tampil abu-abu dan tidak bisa dinyalakan. Itu Android memblokir setelan terbatas karena LilyBloom diinstall dari APK di luar Play Store. Ini perlindungan normal Android buat aplikasi sideload, bukan bug LilyBloom, dan cukup dibuka kuncinya sekali per install.',ja:'「他のアプリの上に表示」など一部の権限は、グレーアウトして有効にできない場合があります。これはPlay Store外のAPKからインストールされたため、Androidが制限付き設定をブロックしている状態です。サイドロードアプリに対するAndroidの通常の保護で、LilyBloomのバグではありません。ロック解除はインストールごとに一度だけです。'},
      {en:['Open **Settings → Apps → LilyBloom Music**.','Tap the **three-dot menu** at the top right of the App info page.','Choose **Allow restricted settings** and confirm with your PIN, fingerprint, or password.','Go back and turn on the permission you needed, for example **Display over other apps**.','Menu wording and placement vary by brand and Android version. If there are no three dots, look on the App info page itself, some phones put the option there after you try to enable a blocked permission once.'],
       id:['Buka **Pengaturan → Aplikasi → LilyBloom Music**.','Ketuk **menu titik tiga** di pojok kanan atas halaman Info aplikasi.','Pilih **Izinkan setelan terbatas** (Allow restricted settings) dan konfirmasi pakai PIN, sidik jari, atau kata sandi.','Kembali, lalu nyalakan izin yang kamu butuhkan, misalnya **Tampil di atas aplikasi lain**.','Kata-kata menu dan posisinya beda-beda tergantung merek dan versi Android. Kalau titik tiga tidak ada, cari di halaman Info aplikasi itu sendiri, sebagian HP menaruh opsinya di sana setelah kamu mencoba menyalakan izin yang diblokir sekali.'],
       ja:['**設定 → アプリ → LilyBloom Music** を開きます。','アプリ情報ページ右上の**三点メニュー**をタップします。','**制限付き設定を許可**を選び、PIN・指紋・パスワードで確認します。','戻って、必要な権限（例: **他のアプリの上に表示**）を有効にします。','メニューの文言と場所はメーカーとAndroidバージョンで異なります。三点メニューがない場合はアプリ情報ページ自体を探してください。ブロックされた権限を一度有効にしようとした後に、そこへ選択肢が出る機種もあります。']}),
    S({en:'First run and updates',id:'Pertama jalan dan update',ja:'初回起動と更新'},
      {en:'Sign in with your YouTube Music account to stream, or skip it and play local files. Home, Explore, Radio, Library, and Search are the five main tabs.',id:'Masuk dengan akun YouTube Music untuk streaming, atau lewati dan putar file lokal. Home, Explore, Radio, Library, dan Search adalah lima tab utama.',ja:'YouTube Musicアカウントでログインしてストリーミングするか、スキップしてローカルファイルを再生できます。Home、Explore、Radio、Library、Searchが5つのメインタブです。'},
      {en:['Updates come from GitHub Releases; the in-app updater checks, downloads the same architecture, and installs over the old version. Your library and settings stay.','Android only, there is no iOS, desktop, or web player.'],
       id:['Update datang dari GitHub Releases; updater di aplikasi mengecek, mengunduh arsitektur yang sama, dan memasang menimpa versi lama. Library dan pengaturan tetap.','Khusus Android, tidak ada player iOS, desktop, atau web.'],
       ja:['更新はGitHub Releasesから。アプリ内アップデーターが確認し、同じアーキテクチャをダウンロードして上書きインストールします。ライブラリと設定は残ります。','Android専用です。iOS・デスクトップ・Web版はありません。']})
  ]
},
{
  id:'player', img:'hero-player', cap:{en:'Player',id:'Player',ja:'プレイヤー'},
  title:{en:'Player and lyrics',id:'Player dan lirik',ja:'プレイヤーと歌詞'},
  intro:{en:'The player is the heart of LilyBloom: artwork or vinyl, synced karaoke lyrics, and controls that stay readable in light and dark mode.',id:'Player adalah jantung LilyBloom: artwork atau vinyl, lirik karaoke sinkron, dan kontrol yang tetap terbaca di mode terang dan gelap.',ja:'プレイヤーはLilyBloomの中心です。アートワークまたはレコード、同期カラオケ歌詞、ライトでもダークでも読みやすいコントロール。'},
  sections:[
    S({en:'Playing music',id:'Memutar musik',ja:'音楽を再生する'},
      {en:'Stream from YouTube Music after signing in, play downloads and cached songs offline, or play local files. Queue, shuffle, repeat, like, and download live in the player and its three-dot menu, including shortcuts to Poster and Lyric video.',id:'Streaming dari YouTube Music setelah masuk, putar unduhan dan lagu cache offline, atau putar file lokal. Antrean, shuffle, repeat, suka, dan unduh ada di player dan menu titik tiganya, termasuk pintasan ke Poster dan Video lirik.',ja:'ログイン後はYouTube Musicからストリーミング、ダウンロードやキャッシュはオフライン再生、ローカルファイルも再生できます。キュー、シャッフル、リピート、いいね、ダウンロードはプレイヤーと三点メニューに。ポスターと歌詞動画へのショートカットもあります。'},
      {en:['Artwork view or spinning vinyl view, switch in Appearance.','The wavy progress bar is clean white in both themes; transport icons stay white over dark artwork even in light mode.','Best Part jumps straight to the chorus when a song supports it.'],
       id:['Tampilan artwork atau vinyl berputar, ganti di Penampilan.','Progress bar bergelombang putih bersih di dua tema; ikon transport tetap putih di atas artwork gelap walau mode terang.','Best Part langsung melompat ke chorus kalau lagunya mendukung.'],
       ja:['アートワーク表示か回転レコード表示かは「外観」で切り替え。','波型プログレスバーは両テーマでクリーンな白。ライトモードでも暗いアートワーク上の操作アイコンは白のまま。','Best Partは対応曲でサビへ直接ジャンプします。']}),
    S({en:'Synced lyrics, translation, romanization',id:'Lirik sinkron, terjemahan, romanisasi',ja:'同期歌詞・翻訳・ローマ字'},
      {en:'Lyrics highlight line by line and word by word in time with the song. Tap a line to seek to it.',id:'Lirik menyorot baris demi baris dan kata demi kata mengikuti lagu. Ketuk baris untuk melompat ke sana.',ja:'歌詞は曲に合わせて行ごと・単語ごとにハイライトされます。行をタップするとそこへシークします。'},
      {en:['**Translate** shows the translation under the original line, it never replaces it.','**Romanization** adds a readable pronunciation line for scripts like Japanese, Korean, or Chinese.','Lyrics come from multiple sources. If a song shows the wrong lyrics or timing, switch the provider in the player, the choice is remembered per song.'],
       id:['**Terjemahan** tampil di bawah baris asli, tidak pernah menggantikannya.','**Romanisasi** menambah baris pelafalan yang terbaca untuk aksara seperti Jepang, Korea, atau Mandarin.','Lirik datang dari banyak sumber. Kalau lirik atau timing-nya salah, ganti provider di player, pilihan diingat per lagu.'],
       ja:['**翻訳**は原文の下に表示され、置き換えることはありません。','**ローマ字**は日本語・韓国語・中国語などの読み方を追加します。','歌詞は複数ソースから取得します。歌詞やタイミングが違う場合はプレイヤーでプロバイダーを切り替えてください。曲ごとに記憶されます。']}),
    S({en:'Lyric styles',id:'Gaya lirik',ja:'歌詞スタイル'},
      {en:'Default plus 18 motion styles, karaoke sweep, word rise, wave, zoom, blur, glitch, bounce, typewriter, flip, rotate, and more. The same styles work in the player, fullscreen lyrics, Floating Lyrics settings, and the lyric-video studio, with a live preview picker.',id:'Default plus 18 gaya gerak, karaoke sweep, word rise, wave, zoom, blur, glitch, bounce, typewriter, flip, rotate, dan lainnya. Gaya yang sama jalan di player, lirik fullscreen, pengaturan Floating Lyrics, dan studio video lirik, dengan pemilih preview langsung.',ja:'Default＋18種のモーションスタイル。カラオケスイープ、ワードライズ、ウェーブ、ズーム、ぼかし、グリッチ、バウンス、タイプライター、フリップ、回転など。プレイヤー、全画面歌詞、フローティング歌詞設定、歌詞動画スタジオで共通、ライブプレビュー付きピッカーで選べます。'},
      {en:['Timing stays precise in every style, the highlight lands on the sung word, not near it.'],
       id:['Timing tetap presisi di semua gaya, sorotan mendarat tepat di kata yang dinyanyikan.'],
       ja:['全スタイルでタイミングは正確。ハイライトは歌われている単語にぴったり合います。']})
  ]
},
{
  id:'overlays', img:'showcase-floating-lyrics', cap:{en:'Floating Lyrics',id:'Floating Lyrics',ja:'フローティング歌詞'},
  title:{en:'Floating Lyrics, Dynamic Island, ambient, widget',id:'Floating Lyrics, Dynamic Island, ambient, widget',ja:'フローティング歌詞・Dynamic Island・アンビエント・ウィジェット'},
  intro:{en:'Lyrics that follow you out of the app, over other apps, around the camera, on the lock screen, and on the home screen. All of these need the overlay or notification permission described in Start here.',id:'Lirik yang mengikutimu keluar aplikasi, di atas aplikasi lain, mengelilingi kamera, di lock screen, dan di home screen. Semuanya butuh izin overlay atau notifikasi yang dijelaskan di Mulai di sini.',ja:'アプリの外まで付いてくる歌詞。他のアプリの上、カメラの周り、ロック画面、ホーム画面で。いずれも「はじめに」のオーバーレイ／通知権限が必要です。'},
  sections:[
    S({en:'Floating Lyrics',id:'Floating Lyrics',ja:'フローティング歌詞'},
      {en:'A small lily bubble floats over other apps. Tap it and a lyric popup opens with the active line centered, context lines softly blurred, progress, and transport controls.',id:'Bubble lily kecil melayang di atas aplikasi lain. Ketuk dan popup lirik terbuka dengan baris aktif di tengah, baris konteks blur tipis, progress, dan kontrol transport.',ja:'小さなユリのバブルが他のアプリの上に浮かびます。タップすると歌詞ポップアップが開き、現在の行が中央に、前後の行は薄くぼけて、プログレスと操作ボタンが表示されます。'},
      {en:['Drag the corner handle to resize; more lyric lines appear as the popup grows, active line always centered.','Scroll the lyrics by hand to peek ahead, it glides back to the active line after a moment.','The gear opens settings: lyric style dropdown, translate, romanization, size, and colors that follow your theme.','The X closes only the popup. The bubble stays pinned at the corner to reopen it.'],
       id:['Seret pegangan pojok untuk resize; baris lirik bertambah saat popup membesar, baris aktif selalu di tengah.','Scroll lirik manual untuk mengintip ke depan, dia meluncur balik ke baris aktif setelah sesaat.','Gerigi membuka pengaturan: dropdown gaya lirik, terjemahan, romanisasi, ukuran, dan warna mengikuti tema.','X hanya menutup popup. Bubble tetap nempel di pojok untuk membukanya lagi.'],
       ja:['角のハンドルをドラッグしてリサイズ。大きくすると行数が増え、現在の行は常に中央。','歌詞を手でスクロールして先を見ることも可能。少しすると現在の行へ戻ります。','歯車から設定: 歌詞スタイル、翻訳、ローマ字、サイズ、テーマ連動カラー。','Xはポップアップだけを閉じます。バブルは角に残り、再度開けます。']}),
    S({en:'Dynamic Island',id:'Dynamic Island',ja:'Dynamic Island'},
      {en:'A capsule sits around the front camera. Tap it and it expands into a card below the status bar with artwork, title, artist, the running lyric line, wavy progress, and transport. Tap outside to collapse.',id:'Kapsul duduk mengelilingi kamera depan. Ketuk dan dia mengembang jadi kartu di bawah status bar berisi artwork, judul, artis, baris lirik berjalan, progress bergelombang, dan transport. Ketuk di luar untuk menutup.',ja:'フロントカメラの周りにカプセルが座ります。タップでステータスバーの下にカードが展開し、アートワーク、タイトル、アーティスト、現在の歌詞、波型プログレス、操作ボタンが表示されます。外をタップで閉じます。'},
      {en:['Calibrate position and size once for your camera cutout. Important: park the capsule slightly below the status bar and camera, not flush with the very top. Android reserves the top strip for the system, so a capsule pushed all the way up cannot receive your tap and the expanded card will never open. A small gap below the camera keeps the capsule touchable, and the expanded card always floors below the status bar with a thin gap.','Idle auto-hide can tuck the capsule away after a set time.','Android limit: system notification icons can still draw above the mini capsule, the status bar layer belongs to the system, and no app overlay can cover it without Accessibility, which LilyBloom deliberately does not use.'],
       id:['Kalibrasi posisi dan ukuran sekali untuk lubang kameramu. Penting: parkir kapsulnya sedikit di bawah status bar dan kamera, jangan nempel paling atas. Android mencadangkan strip paling atas buat sistem, jadi kapsul yang didorong sampai mentok ke atas tidak bisa menerima ketukanmu dan kartu terbukanya tidak akan pernah muncul. Jarak kecil di bawah kamera bikin kapsul tetap bisa disentuh, dan kartu terbuka selalu berhenti di bawah status bar dengan jarak tipis.','Auto-hide bisa menyembunyikan kapsul setelah waktu tertentu.','Batas Android: ikon notifikasi sistem tetap bisa tampil di atas mini capsule, layer status bar milik sistem, dan overlay aplikasi tidak bisa menutupnya tanpa Accessibility, yang sengaja tidak dipakai LilyBloom.'],
       ja:['カメラ穴に合わせて位置とサイズを一度調整。展開カードは常にステータスバーとカメラの下に薄い隙間を空けて止まります。','アイドル自動非表示で、一定時間後にカプセルを隠せます。','Androidの制限: システム通知アイコンはミニカプセルの上に表示される場合があります。ステータスバーはシステムのレイヤーで、Accessibilityなしでは覆えません。LilyBloomは意図的に使いません。']}),
    S({en:'Ambient lock screen',id:'Ambient lock screen',ja:'アンビエント・ロック画面'},
      {en:'When the screen wakes, ambient shows full-screen artwork with karaoke lyrics, translate and romanization under the original, and progress, without unlocking into the app.',id:'Saat layar bangun, ambient menampilkan artwork fullscreen dengan lirik karaoke, terjemahan dan romanisasi di bawah aslinya, dan progress, tanpa membuka aplikasi.',ja:'画面が点くと、アンビエントが全画面アートワークとカラオケ歌詞、原文下の翻訳・ローマ字、プログレスを表示します。アプリを開く必要はありません。'},
      {en:['It runs through a high-importance notification channel with a full-screen intent, allow notifications and full-screen display for LilyBloom, or ambient cannot appear.','Unlocking returns you to wherever you were, not into LilyBloom home.'],
       id:['Dia jalan lewat channel notifikasi importance tinggi dengan full-screen intent, izinkan notifikasi dan tampilan fullscreen untuk LilyBloom, atau ambient tidak bisa muncul.','Unlock mengembalikanmu ke tempat sebelumnya, bukan ke home LilyBloom.'],
       ja:['高重要度の通知チャンネルとフルスクリーンインテントで動作します。LilyBloomの通知と全画面表示を許可しないと表示されません。','ロック解除後は元の場所に戻り、LilyBloomのホームには入りません。']}),
    S({en:'Home-screen widget',id:'Widget home screen',ja:'ホーム画面ウィジェット'},
      {en:'A modern vinyl widget you can resize freely across your launcher grid. The vinyl stays still by design, no battery-hungry spinning, with artwork, lyric line, progress, favorite, transport, ambient, and Floating Lyrics shortcuts depending on size. When you first place the widget, a setup screen lets you choose which shortcut icons appear, including the Floating Lyrics icon.',id:'Widget vinyl modern yang bisa di-resize bebas mengikuti grid launcher. Vinyl-nya diam memang disengaja, tidak boros baterai berputar, dengan artwork, baris lirik, progress, favorit, transport, ambient, dan pintasan Floating Lyrics tergantung ukuran. Saat pertama memasang widget, ada layar pengaturan buat memilih ikon pintasan mana yang muncul, termasuk ikon Floating Lyrics.',ja:'2×2、4×2、4×4、4×1のモダンなレコードウィジェット。レコードは意図的に静止し、バッテリーを食いません。サイズに応じてアートワーク、歌詞行、プログレス、お気に入り、操作、アンビエント、イコライザーへのショートカット付き。'},
      {en:['Add it from your launcher widget picker, choose your shortcut icons on the setup screen, then resize freely, navigation buttons stay inside the widget at every size.'],
       id:['Tambahkan dari pemilih widget launcher, pilih ikon pintasanmu di layar pengaturan, lalu resize bebas, tombol navigasi tetap di dalam widget di semua ukuran.'],
       ja:['ランチャーのウィジェット選択から追加してリサイズ。どのサイズでもボタンはウィジェット内に収まります。']})
  ]
},
{
  id:'poster', img:'poster-studio', localized:'poster-studio', cap:{en:'Poster studio',id:'Studio poster',ja:'ポスタースタジオ'},
  title:{en:'Poster studio',id:'Studio poster',ja:'ポスタースタジオ'},
  intro:{en:'Turn a photo and up to five song cards into a shareable poster, image, video, GIF, or a real motion photo with sound.',id:'Ubah foto dan sampai lima kartu lagu jadi poster siap bagikan, gambar, video, GIF, atau motion photo beneran bersuara.',ja:'写真と最大5枚の曲カードを、共有できるポスターに。画像、動画、GIF、音付きの本物のモーションフォトまで。'},
  sections:[
    S({en:'Build the poster',id:'Susun posternya',ja:'ポスターを作る'},
      {en:'Open Poster from a song or the Library tile. Tabs along the bottom: Photo, Songs, Cards, Backdrop, Effects. Music pauses while you edit and resumes when you leave.',id:'Buka Poster dari lagu atau tile Library. Tab di bawah: Foto, Lagu, Kartu, Latar, Efek. Musik jeda selama mengedit dan lanjut saat keluar.',ja:'曲またはライブラリのタイルからポスターを開きます。下部タブは写真、曲、カード、背景、効果。編集中は音楽が止まり、離れると再開します。'},
      {en:['Pick up to **5 song cards** from liked songs or playlists; arrange them with presets like Ring, or move, resize, tilt, and angle each card in 3D by hand.','**Split layer** separates your photo into background and subject, so a card can sit behind the person and in front of the background, or remove/restore the background and use a custom one. The subject-in-front merge is an option, never forced.','Backgrounds: automatic blur from artwork, sharp artwork, monochrome, presets, or your own photo at original resolution.','Card effects include liquid glass, looping shine, and glossy bubble; apply to all cards or per card.'],
       id:['Pilih sampai **5 kartu lagu** dari lagu disukai atau playlist; susun dengan preset seperti Ring, atau geser, resize, miringkan, dan atur sudut 3D tiap kartu manual.','**Pisah layer** memisahkan foto jadi background dan subjek, jadi kartu bisa di belakang orang dan di depan background, atau hapus/kembalikan background dan pakai background sendiri. Gabungan subjek di depan itu pilihan, tidak pernah dipaksa.','Latar: blur otomatis dari artwork, artwork tajam, monokrom, preset, atau fotomu sendiri resolusi asli.','Efek kartu termasuk liquid glass, kilau berputar, dan bubble glossy; terapkan ke semua kartu atau per kartu.'],
       ja:['いいねした曲やプレイリストから**最大5枚の曲カード**を選択。Ringなどのプリセットで並べるか、手で移動・リサイズ・傾斜・3D角度を調整。','**レイヤー分割**で写真を背景と被写体に分け、カードを人物の後ろ・背景の前に置けます。背景の削除/復元やカスタム背景も可能。被写体を前に重ねるのは任意で、強制されません。','背景: アートワークの自動ぼかし、シャープなアートワーク、モノクロ、プリセット、または自分の写真（原寸）。','カード効果はリキッドグラス、ループする輝き、光沢バブル。全カード一括も個別も可能。']}),
    S({en:'Export',id:'Ekspor',ja:'書き出し'},
      {en:'Tap the check at the top right for format, duration, frame rate, quality, and size estimate, the estimate matches the real file closely.',id:'Ketuk centang kanan atas untuk format, durasi, frame rate, kualitas, dan estimasi ukuran, estimasinya dekat dengan file aslinya.',ja:'右上のチェックから形式、長さ、フレームレート、画質、サイズ見積もりを設定。見積もりは実ファイルにかなり近いです。'},
      {en:['**Image**, a still poster.','**Video**, with the song sound you pick and preview, starting where you set it; Best Part can jump to the chorus.','**GIF**, silent, adaptive palette with dithering so gradients stay smooth.','**Motion photo**, official format: a JPEG with an MP4 and metadata inside, moves with sound in Google Photos, shows as a still in galleries that do not support it.','Durations 10/15/30 seconds or custom, 60/90/120 fps options, ratios including 9:16 for stories and shorts.','The LilyBloom Music watermark is always on, it is how people find the app, and its position can be moved among six template spots.'],
       id:['**Gambar**, poster diam.','**Video**, dengan suara lagu yang kamu pilih dan preview, mulai dari titik yang kamu atur; Best Part bisa lompat ke chorus.','**GIF**, tanpa suara, palet adaptif dengan dithering biar gradasi tetap halus.','**Motion photo**, format resmi: JPEG berisi MP4 dan metadata, bergerak bersuara di Google Photos, diam di galeri yang tidak mendukung.','Durasi 10/15/30 detik atau custom, pilihan 60/90/120 fps, rasio termasuk 9:16 buat story dan shorts.','Watermark LilyBloom Music selalu nyala, dari situlah orang menemukan aplikasinya, dan posisinya bisa dipindah di enam titik template.'],
       ja:['**画像**, 静止ポスター。','**動画**, 選んでプレビューした曲の音付き。開始位置も設定可能、Best Partでサビへ。','**GIF**, 無音。適応パレットとディザリングでグラデーションを滑らかに。','**モーションフォト**, 公式形式。MP4とメタデータ入りのJPEGで、Googleフォトでは音付きで動き、非対応ギャラリーでは静止画。','長さは10/15/30秒またはカスタム、60/90/120fps、ストーリー向け9:16など比率も選択可能。','LilyBloom Musicのウォーターマークは常に表示されます。アプリを見つけてもらうためで、位置は6つのテンプレートから選べます。']})
  ]
},
{
  id:'lyric-video', img:'lyric-video-code', localized:'lyric-video-code', cap:{en:'Lyric video · Code',id:'Video lirik · Code',ja:'歌詞動画 · Code'},
  title:{en:'Lyric video studio',id:'Studio video lirik',ja:'歌詞動画スタジオ'},
  intro:{en:'One song, the lines you choose, rendered as a vertical lyric video, including the Code style that types your lyrics like a program.',id:'Satu lagu, baris yang kamu pilih, dirender jadi video lirik vertikal, termasuk gaya Code yang mengetik lirikmu seperti program.',ja:'1曲、選んだ行を縦型の歌詞動画に。歌詞をプログラムのようにタイプするCodeスタイルも。'},
  sections:[
    S({en:'Styles: Focus, Lyrics, Card, Code',id:'Gaya: Fokus, Lirik, Kartu, Code',ja:'スタイル: フォーカス・歌詞・カード・Code'},
      {en:'Tabs: Lyrics, Card, Backdrop, Effects, Export. Pick the lines, and the song audio always syncs to the selected lyrics, no selection, no sound. Entering the studio resets to Default style with sliders at zero, so every video starts clean.',id:'Tab: Lirik, Kartu, Latar, Efek, Ekspor. Pilih barisnya, dan audio lagu selalu sinkron ke lirik terpilih, tanpa pilihan, tanpa suara. Masuk studio mereset ke gaya Default dengan slider nol, jadi tiap video mulai bersih.',ja:'タブは歌詞、カード、背景、効果、書き出し。行を選ぶと曲の音声が選択した歌詞に同期します。選択なしでは無音。スタジオに入るとDefaultスタイル・スライダー0にリセットされ、毎回クリーンに始まります。'},
      {en:['**Card**, a huge fullscreen player card: artwork, title, artist, running lyrics inside, liquid-glass surroundings. Lyrics never leak outside the card.','Backgrounds start from sharp high-resolution artwork, then blur or monochrome is applied, never a blurry source.'],
       id:['**Kartu**, kartu player fullscreen raksasa: artwork, judul, artis, lirik berjalan di dalam, sekelilingnya liquid glass. Lirik tidak pernah bocor keluar kartu.','Latar mulai dari artwork tajam resolusi tinggi, baru blur atau monokrom diterapkan, bukan sumber buram.'],
       ja:['**カード**, 全画面の大きなプレイヤーカード。アートワーク、タイトル、アーティスト、流れる歌詞が中に入り、周囲はリキッドグラス。歌詞がカードの外に漏れることはありません。','背景は高解像度のシャープなアートワークから作り、ぼかしやモノクロを適用します。ぼやけた素材は使いません。']}),
    S({en:'Code style',id:'Gaya Code',ja:'Codeスタイル'},
      {en:'Your lyrics become source code, typed live with a cursor, autocomplete popup, and the active line highlighted while past lines dim and blur. Future lines do not exist yet, they are typed when their moment comes.',id:'Lirikmu jadi source code, diketik langsung dengan kursor, popup autocomplete, dan baris aktif tersorot sementara baris lewat meredup dan blur. Baris masa depan belum ada, diketik saat waktunya tiba.',ja:'歌詞がソースコードになり、カーソルとオートコンプリート付きでライブタイプされます。現在の行がハイライトされ、過去の行は暗くぼけます。未来の行はまだ存在せず、その瞬間にタイプされます。'},
      {en:['Code in **27 programming languages**, real syntax differences, nested structure with progressive indentation, strings that connect line to line, and **TypeScript** identifiers woven in.','A transparent glass header sits inside the frame with rounded-square artwork, title, and artist; the code fills the screen edge to edge over your chosen background.','Cameras: **Flexible** (moves and zooms in every direction, even flips in 3D without flipping the text), **Horizontal**, **Zoom focus**, and **Cinematic**.','If the song starts with an empty intro, the opening syntax types during the gap and lands exactly on the first lyric.'],
       id:['Code dalam **27 bahasa pemrograman**, beda sintaks beneran, struktur bersarang dengan indentasi progresif, string yang menyambung antarbaris, dan identifier **TypeScript** terselip.','Header kaca transparan di dalam frame dengan artwork kotak membulat, judul, dan artis; code memenuhi layar tepi ke tepi di atas latar pilihanmu.','Kamera: **Fleksibel** (bergerak dan zoom ke segala arah, bahkan flip 3D tanpa membalik teks), **Horizontal**, **Zoom fokus**, dan **Sinematik**.','Kalau lagu mulai dengan intro kosong, sintaks pembuka diketik selama jeda dan mendarat tepat di lirik pertama.'],
       ja:['**27のプログラミング言語**のCode。実際の構文の違い、段階的インデントのネスト構造、行をまたぐ文字列、**TypeScript**の識別子も織り込まれます。','透明なガラスヘッダーがフレーム内にあり、角丸四角のアートワーク、タイトル、アーティストを表示。コードは選んだ背景の上に画面いっぱいに広がります。','カメラは**フレキシブル**（全方向移動・ズーム、テキストを反転させない3Dフリップも）、**水平**、**ズームフォーカス**、**シネマティック**。','イントロが空の場合、冒頭の構文がその間にタイプされ、最初の歌詞にぴったり着地します。']}),
    S({en:'Export quality',id:'Kualitas ekspor',ja:'書き出し品質'},
      {en:'1080p at 60 fps exports at about 6 Mbps, sharp, and roughly half the size of an uncompressed-feeling export. A 30-second video lands near 23 MB. Lower the frame rate or resolution for smaller files.',id:'1080p 60 fps diekspor sekitar 6 Mbps, tajam, dan kira-kira separuh ukuran ekspor yang terasa tanpa kompresi. Video 30 detik sekitar 23 MB. Turunkan frame rate atau resolusi buat file lebih kecil.',ja:'1080p・60fpsは約6Mbpsで書き出されます。シャープで、無圧縮感のある書き出しの約半分のサイズ。30秒動画で約23MB。小さくしたい場合はフレームレートや解像度を下げてください。'},
      {en:['On weak phones the Code preview can lag while editing, the exported video itself is rendered frame by frame and stays smooth and on time.'],
       id:['Di HP lemah preview Code bisa lag saat mengedit, video hasil ekspornya dirender frame demi frame dan tetap mulus tepat waktu.'],
       ja:['弱いスマホでは編集中のCodeプレビューが重い場合があります。書き出された動画自体はフレームごとにレンダリングされ、滑らかで正確です。']})
  ]
},
{
  id:'library', img:'feature-library', cap:{en:'Library',id:'Library',ja:'ライブラリ'},
  title:{en:'Library, playlists, Spotify import, Canvas',id:'Library, playlist, impor Spotify, Canvas',ja:'ライブラリ・プレイリスト・Spotifyインポート・Canvas'},
  intro:{en:'Your collection, in bloom, liked songs, playlists, downloads, local files, listening stats, and imports that match themselves to playable songs.',id:'Koleksimu, in bloom, lagu disukai, playlist, unduhan, file lokal, statistik dengar, dan impor yang mencocokkan dirinya ke lagu yang bisa diputar.',ja:'あなたのコレクションを、in bloomに。いいね、プレイリスト、ダウンロード、ローカルファイル、再生統計、そして再生可能な曲へ自動でマッチするインポート。'},
  sections:[
    S({en:'Library basics',id:'Dasar Library',ja:'ライブラリの基本'},
      {en:'Playlists, downloads, and cached songs are counted at the top; listening experience cards show minutes listened and top songs; local music plays files from your phone.',id:'Playlist, unduhan, dan lagu cache dihitung di atas; kartu pengalaman dengar menunjukkan menit mendengarkan dan lagu teratas; musik lokal memutar file dari HP kamu.',ja:'上部にプレイリスト、ダウンロード、キャッシュ曲数。リスニングカードには再生時間とトップ曲。ローカル音楽は端末のファイルを再生します。'},
      {en:['Downloads and the song cache keep music playing offline.','A 256 MB prefetch cache quietly prepares artwork and lyrics for the previous and next songs, so skipping feels instant. Songs already in the cache are not stored twice.','Thumbnails retry automatically when the network drops them.'],
       id:['Unduhan dan cache lagu membuat musik tetap jalan offline.','Cache prefetch 256 MB diam-diam menyiapkan artwork dan lirik lagu sebelum dan sesudahnya, jadi skip terasa instan. Lagu yang sudah di cache tidak disimpan dua kali.','Thumbnail mencoba lagi otomatis saat jaringan menjatuhkannya.'],
       ja:['ダウンロードと曲キャッシュでオフライン再生ができます。','256MBのプリフェッチキャッシュが前後の曲のアートワークと歌詞を静かに準備し、スキップが瞬時に感じられます。キャッシュ済みの曲は二重保存されません。','サムネイルはネットワークで落ちても自動で再試行します。']}),
    S({en:'Spotify playlist import',id:'Impor playlist Spotify',ja:'Spotifyプレイリストのインポート'},
      {en:'Import a Spotify playlist and LilyBloom automatically matches each track to the same song on YouTube Music, so the imported playlist actually plays here. Spotify is an import source only, LilyBloom does not stream from Spotify.',id:'Impor playlist Spotify dan LilyBloom otomatis mencocokkan tiap trek ke lagu yang sama di YouTube Music, jadi playlist impornya benar-benar bisa diputar di sini. Spotify hanya sumber impor, LilyBloom tidak streaming dari Spotify.',ja:'Spotifyプレイリストをインポートすると、各トラックがYouTube Musicの同じ曲に自動マッチし、そのまま再生できます。Spotifyはインポート元のみで、LilyBloomはSpotifyからストリーミングしません。'},
      {en:['Imported songs can show **Spotify Canvas**, the looping vertical video, fullscreen in the player when a Canvas exists.'],
       id:['Lagu impor bisa menampilkan **Spotify Canvas**, video vertikal berputar, fullscreen di player kalau Canvas-nya ada.'],
       ja:['インポートした曲は、Canvasがあれば**Spotify Canvas**（ループする縦動画）をプレイヤーに全画面表示できます。']}),
    S({en:'Home, Explore, Radio, Search',id:'Home, Explore, Radio, Search',ja:'Home・Explore・Radio・Search'},
      {en:'Home greets you with your streak and recent listening; Explore and Radio surface new music; Search finds songs, albums, artists, and playlists across YouTube Music and your library.',id:'Home menyambutmu dengan streak dan dengaran terakhir; Explore dan Radio memunculkan musik baru; Search menemukan lagu, album, artis, dan playlist di YouTube Music dan library kamu.',ja:'Homeはストリークと最近の再生で迎えます。ExploreとRadioは新しい音楽を、SearchはYouTube Musicとライブラリから曲・アルバム・アーティスト・プレイリストを探します。'},
      {en:[] ,id:[],ja:[]})
  ]
},
{
  id:'audio', img:'feature-equalizer-widget', cap:{en:'Equalizer',id:'Equalizer',ja:'イコライザー'},
  title:{en:'Equalizer, audio, recognize',id:'Equalizer, audio, kenali lagu',ja:'イコライザー・オーディオ・曲認識'},
  intro:{en:'Shape the sound honestly, no inflated “lossless streaming” claims, just real controls and real format information.',id:'Bentuk suaranya dengan jujur, tanpa klaim “streaming lossless” yang dibesar-besarkan, hanya kontrol beneran dan info format beneran.',ja:'音を正直に整えます。「ロスレスストリーミング」のような誇張はなし。本物のコントロールと本物のフォーマット情報だけ。'},
  sections:[
    S({en:'Equalizer: Dynamic, Manual, Tone',id:'Equalizer: Dynamic, Manual, Tone',ja:'イコライザー: Dynamic・Manual・Tone'},
      {en:'Manual gives you seven bands with presets. Dynamic adapts. Tone goes further:',id:'Manual memberi tujuh band dengan preset. Dynamic beradaptasi. Tone melangkah lebih jauh:',ja:'Manualは7バンドとプリセット。Dynamicは適応します。Toneはさらに先へ:'},
      {en:['**Tempo and pitch** sliders in percent, speed a song up or slow it down, shift its pitch.','**Sample rate and balance** knobs for output tuning and left-right balance.','Sliders are liquid-bubble style in both themes: light mode sliders are neutral black and white, same design as dark, no green.'],
       id:['Slider **tempo dan pitch** dalam persen, percepat atau perlambat lagu, geser pitch-nya.','Knob **sample rate dan balance** buat tuning output dan keseimbangan kiri-kanan.','Slider gaya liquid bubble di dua tema: slider mode terang netral hitam putih, desain sama kayak gelap, tanpa hijau.'],
       ja:['**テンポとピッチ**の％スライダー。曲を速く／遅くしたり、ピッチをずらしたり。','**サンプルレートとバランス**のノブで出力調整と左右バランス。','スライダーは両テーマでリキッドバブル式。ライトモードもダークと同じ中立な白黒デザインで、緑はありません。']}),
    S({en:'Honest audio information',id:'Info audio yang jujur',ja:'正直なオーディオ情報'},
      {en:'The audiophile panel shows the actual format, bitrate, and sample rate of what is playing, straight from the stream or file. Streaming quality is whatever the source provides, LilyBloom will not relabel it as something it is not.',id:'Panel audiophile menunjukkan format, bitrate, dan sample rate sebenarnya dari yang sedang diputar, langsung dari stream atau file. Kualitas streaming adalah apa yang sumber sediakan, LilyBloom tidak akan melabelinya jadi sesuatu yang bukan.',ja:'オーディオファイルパネルは、再生中の実際のフォーマット、ビットレート、サンプルレートをストリームやファイルからそのまま表示します。ストリーミング品質はソース次第で、LilyBloomが偽って表示することはありません。'},
      {en:[],id:[],ja:[]}),
    S({en:'Recognize song',id:'Kenali lagu',ja:'曲を認識'},
      {en:'Hear a song somewhere? Recognize listens through the microphone for a few seconds and identifies it, then offers to play, like, or add it. The microphone is used only while recognizing.',id:'Dengar lagu di suatu tempat? Kenali lagu mendengarkan lewat mikrofon beberapa detik dan mengidentifikasinya, lalu menawarkan putar, suka, atau tambah. Mikrofon hanya dipakai selama mengenali.',ja:'どこかで曲を聞いたら、曲認識がマイクで数秒聞いて特定し、再生・いいね・追加を提案します。マイクは認識中だけ使われます。'},
      {en:[],id:[],ja:[]})
  ]
},
{
  id:'appearance', img:'open-source-about-settings', cap:{en:'About and settings',id:'Tentang dan pengaturan',ja:'概要と設定'},
  title:{en:'Appearance, profile, streak, custom identity',id:'Penampilan, profil, streak, identitas custom',ja:'外観・プロフィール・ストリーク・カスタム表示'},
  intro:{en:'Make LilyBloom look like yours, themes, icons, your name on the home screen, and a streak that grows with your listening.',id:'Buat LilyBloom terlihat punyamu, tema, ikon, namamu di home screen, dan streak yang tumbuh bersama dengaranmu.',ja:'LilyBloomを自分らしく。テーマ、アイコン、ホーム画面の名前、そして再生と一緒に育つストリーク。'},
  sections:[
    S({en:'Themes and languages',id:'Tema dan bahasa',ja:'テーマと言語'},
      {en:'Light mode, AMOLED dark mode, and system-following. The splash screen, slogan “Your sound in bloom”, and neutral monochrome design carry through the whole app; color comes from your music.',id:'Mode terang, mode gelap AMOLED, dan mengikuti sistem. Splash screen, slogan “Your sound in bloom”, dan desain monokrom netral mengalir di seluruh aplikasi; warna datang dari musikmu.',ja:'ライトモード、AMOLEDダークモード、システム連動。スプラッシュ、スローガン「Your sound in bloom」、中立なモノクロデザインがアプリ全体を通ります。色は音楽から来ます。'},
      {en:['22 interface languages in total, with formal in-app Help and FAQ.','20 built-in app icons to choose from, plus your own custom icon below.'],
       id:['Total 22 bahasa antarmuka, dengan Bantuan dan FAQ formal di aplikasi.','20 ikon aplikasi bawaan untuk dipilih, plus ikon custom kamu sendiri di bawah.'],
       ja:['合計22のインターフェース言語。アプリ内ヘルプとFAQは丁寧な文体です。','内蔵アプリアイコン20種に加え、下記のカスタムアイコンも。']}),
    S({en:'Custom name and icon',id:'Nama dan ikon custom',ja:'カスタム名とアイコン'},
      {en:'In Settings, set a custom app name and pick or upload a custom icon. Android applies this as a pinned shortcut on your home screen, the original LilyBloom entry stays in the app drawer, because Android does not let apps rename their real launcher entry. That is an Android limit, not a bug.',id:'Di Pengaturan, atur nama aplikasi custom dan pilih atau unggah ikon custom. Android menerapkannya sebagai pintasan tersemat di home screen, entri LilyBloom asli tetap di app drawer, karena Android tidak mengizinkan aplikasi mengganti nama entri launcher aslinya. Itu batas Android, bukan bug.',ja:'設定でカスタムアプリ名とアイコンを設定できます。Androidではホーム画面へのピン留めショートカットとして適用され、元のLilyBloomはアプリドロワーに残ります。Androidが本物のランチャー項目の改名を許さないためで、バグではありません。'},
      {en:[],id:[],ja:[]}),
    S({en:'Profile and listening streak',id:'Profil dan streak dengar',ja:'プロフィールとリスニングストリーク'},
      {en:'Your profile gathers listening minutes, top songs, member-since, and a daily streak with 9 levels to grow through. Grammar is honest too: “1 day in a row”, then “2 days in a row”.',id:'Profilmu mengumpulkan menit mendengarkan, lagu teratas, member sejak, dan streak harian dengan 9 level untuk ditumbuhi. Tata bahasanya juga jujur: “1 day in a row”, lalu “2 days in a row”.',ja:'プロフィールには再生時間、トップ曲、登録日、そして9段階で育つ毎日のストリークが集まります。文法も正直に「1 day in a row」から「2 days in a row」へ。'},
      {en:[],id:[],ja:[]})
  ]
},

{
  id:'together', img:'feature-listen-together', cap:{en:'Listen Together',id:'Listen Together',ja:'Listen Together'},
  title:{en:'Listen Together, Guess the Song, Glass Stage, Mix, Replay',id:'Listen Together, Tebak Lagu, Glass Stage, Mix, Replay',ja:'Listen Together・曲当て・Glass Stage・Mix・Replay'},
  intro:{en:'The social and stage side of LilyBloom, rooms that stay in sync, a fair song game, a landscape stage, gentle transitions, and stories from your listening.',id:'Sisi sosial dan panggung LilyBloom, room yang tetap sinkron, game lagu yang adil, panggung landscape, transisi lembut, dan cerita dari dengaranmu.',ja:'LilyBloomのソーシャルとステージ。同期するルーム、公平な曲当て、横向きステージ、穏やかな遷移、再生のストーリー。'},
  sections:[
    S({en:'Listen Together rooms',id:'Room Listen Together',ja:'Listen Togetherルーム'},
      {en:'Create a room or join with a code, link, or QR. The official server holds up to 30 people per room, parties are unlimited, and a room can last up to 12 hours. Switching apps or going offline does not kick you out; the room ends when everyone leaves manually.',id:'Buat room atau gabung pakai kode, link, atau QR. Server resmi menampung sampai 30 orang per room, party tidak dibatasi, room bisa sampai 12 jam. Pindah aplikasi atau offline tidak mengeluarkanmu; room berakhir saat semua keluar manual.',ja:'ルームを作るか、コード・リンク・QRで参加。公式サーバーは1ルーム最大30人、パーティー数は無制限、ルームは最大12時間。アプリ切替やオフラインで退出させられず、全員が手動で出ると終了します。'},
      {en:['Chat supports animated GIFs and motion photos, swipe to reply, tap a quote to jump to the original message, and a typing indicator with photo.','Host and co-host controls include vote skip and the host-only “only I control the music” toggle.','Your custom profile, name and avatar, syncs into the room.','Plain codes join rooms on the same server; links and QR carry the server address, including self-hosted servers.'],
       id:['Chat mendukung GIF animasi dan motion photo, swipe untuk membalas, ketuk kutipan untuk loncat ke pesan asal, dan indikator mengetik dengan foto.','Kontrol host dan co-host termasuk vote skip dan toggle khusus host “hanya aku yang mengatur musik”.','Profil custom, nama dan avatar, sinkron ke room.','Kode polos gabung room di server yang sama; link dan QR membawa alamat server, termasuk self-hosted.'],
       ja:['チャットはアニメーションGIFとモーションフォト、スワイプ返信、引用タップで元メッセージへ、写真付き入力中表示に対応。','ホストと共同ホストにはvote skipと、ホストだけの「音楽操作は私だけ」トグル。','カスタムプロフィール、名前とアバターがルームに同期。','短いコードは同じサーバー用。リンクとQRはセルフホスト含めサーバー住所を持ちます。']}),
    S({en:'Guess the Song',id:'Tebak Lagu',ja:'曲当てゲーム'},
      {en:'Solo ABCDE rounds from your history, liked songs, downloads, playlists, or local music, or a Pool Race Duel where each player contributes one to five songs to one shared pool.',id:'Ronde Solo ABCDE dari riwayat, lagu disukai, unduhan, playlist, atau musik lokal, atau Duel Balapan Pool di mana tiap pemain menyumbang satu sampai lima lagu ke satu pool bersama.',ja:'履歴、いいね、ダウンロード、プレイリスト、ローカル音楽からのソロABCDE。または各プレイヤーが1から5曲を共有プールに出すPool Race Duel。'},
      {en:['Your own contributed song is never given to you to answer.','Five hints per game, no refill. Wrong answers score zero.','No typing titles, so songs in every language and script stay fair.'],
       id:['Lagu sumbanganmu sendiri tidak pernah diberikan kepadamu untuk dijawab.','Hint total lima per game, tidak refill. Jawaban salah nol poin.','Tanpa mengetik judul, lagu semua bahasa dan aksara tetap adil.'],
       ja:['自分の出した曲が自分への問題になることはありません。','ヒントは1ゲーム合計5回、補充なし。不正解は0点。','タイトル入力なしで、どの言語・文字の曲も公平です。']}),
    S({en:'Glass Stage, Mix, Replay Stories',id:'Glass Stage, Mix, Replay Stories',ja:'Glass Stage・Mix・Replay Stories'},
      {en:'Glass Stage is the landscape player, artwork in the middle, lyrics and queue in glass panels, clock, date, and battery overlay, and captions that do not cover the artwork. Mix blends track changes with Sambung crossfade or Tumpuk overlap for 3, 5, 8, or 12 seconds, off by default. Replay Stories turn listening into Bloom Glass, Cover Story, and Editorial Mono stories.',id:'Glass Stage adalah player landscape, artwork di tengah, lirik dan antrean dalam panel kaca, overlay jam, tanggal, baterai, dan caption yang tidak menutupi artwork. Mix menyambung pergantian lagu dengan Sambung crossfade atau Tumpuk overlap 3, 5, 8, atau 12 detik, mati secara default. Replay Stories mengubah dengaran jadi cerita Bloom Glass, Cover Story, dan Editorial Mono.',ja:'Glass Stageは横向きプレイヤー。中央にアートワーク、ガラスパネルに歌詞とキュー、時計・日付・バッテリー、アートワークを隠さないキャプション。Mixは3・5・8・12秒のクロスフェード／オーバーラップで曲をつなぎ、初期状態はオフ。Replay StoriesはBloom Glass、Cover Story、Editorial Monoのストーリーにします。'},
      {en:['Replay audio pauses automatically in the background and the next slide is not prepared until you return.','Reduce Motion is respected.'],
       id:['Audio Replay jeda otomatis di background dan slide berikutnya tidak disiapkan sampai kamu kembali.','Reduce Motion dihormati.'],
       ja:['Replayの音声はバックグラウンドで自動停止し、戻るまで次のスライドを準備しません。','Reduce Motionを尊重します。']}),
    S({en:'Liquid glass, aurora, offsets',id:'Liquid glass, aurora, offset',ja:'リキッドグラス・オーロラ・オフセット'},
      {en:'Prismal liquid glass shapes the bottom bar, mini player, dialogs, menus, popups, top bar, sliders, and volume thumb. Reduce blur can be set per surface, while the selection pill and thumbs stay glass. Aurora sits lower and its drift can be turned off everywhere.',id:'Liquid glass Prismal membentuk bottom bar, mini player, dialog, menu, popup, top bar, slider, dan thumb volume. Kurangi blur bisa per permukaan, pill seleksi dan thumb tetap kaca. Aurora lebih rendah dan drift-nya bisa dimatikan di semua halaman.',ja:'Prismalリキッドグラスがボトムバー、ミニプレイヤー、ダイアログ、メニュー、ポップアップ、トップバー、スライダー、音量つまみを形作ります。ぼかし軽減は面ごとに設定でき、選択ピルとつまみはガラスのまま。オーロラは低く、漂いは全ページで止められます。'},
      {en:['Player lyric offset and lyric-video offset both use LRC convention, plus earlier, minus later.','Lyric video has its own Prismal slider and minus/plus buttons, -5 to +5 seconds in 0.1 second steps, separate from the player offset.','In Code style, the last line before an instrumental finishes at normal speed, then the closing syntax and next prefix type through the gap and finish just before the next lyric. The intro works the same way.'],
       id:['Offset lirik player dan video lirik sama-sama konvensi LRC, plus mempercepat, minus melambatkan.','Video lirik punya slider Prismal sendiri dan tombol minus/plus, -5 sampai +5 detik langkah 0,1 detik, terpisah dari offset player.','Di gaya Code, baris terakhir sebelum instrumental selesai dengan kecepatan normal, lalu syntax penutup dan prefix berikutnya diketik sepanjang jeda dan selesai tepat sebelum lirik berikutnya. Intro sama.'],
       ja:['プレイヤーと歌詞動画のオフセットはどちらもLRC方式。プラスで早く、マイナスで遅く。','歌詞動画には専用Prismalスライダーとマイナス／プラスボタン。-5から+5秒、0.1秒刻みで、プレイヤーとは別です。','Codeでは、インストゥルメンタル前の最後の行が通常速度で終わり、閉じ構文と次の接頭辞が間奏中にタイプされ、次の歌詞の直前に終わります。イントロも同じです。']})
  ]
},
{
  id:'troubleshoot', img:null,
  title:{en:'Troubleshooting',id:'Troubleshoot',ja:'トラブルシューティング'},
  intro:{en:'The fixes that solve almost everything, in the order to try them.',id:'Solusi yang menyelesaikan hampir semuanya, dalam urutan mencobanya.',ja:'ほぼ全てを解決する対処法を、試す順番に。'},
  sections:[
    S({en:'Install blocked by Play Protect',id:'Install diblokir Play Protect',ja:'Play Protectにインストールをブロックされる'},
      {en:'A scan during install is normal. A hard block with no “install anyway” means an old build that declared Accessibility or a notification listener. The current release declares neither and installs clean with Play Protect on, download it fresh from the official GitHub Release and uninstall the old build first if it refuses to update.',id:'Pindaian saat install itu normal. Blokir keras tanpa “tetap install” berarti build lama yang mendeklarasikan Accessibility atau notification listener. Rilis sekarang tidak mendeklarasikan keduanya dan install bersih dengan Play Protect nyala, unduh baru dari GitHub Release resmi dan uninstall build lama dulu kalau menolak update.',ja:'インストール時のスキャンは正常です。「それでもインストール」なしの完全ブロックは、Accessibilityや通知リスナーを宣言した古いビルドの印です。現在のリリースはどちらも宣言せず、Play Protect有効でもクリーンにインストールできます。公式GitHub Releaseから新しくダウンロードし、更新できない場合は古いビルドを先にアンインストールしてください。'},
      {en:[],id:[],ja:[]}),
    S({en:'A permission is greyed out and cannot be turned on',id:'Izin abu-abu dan tidak bisa dinyalakan',ja:'権限がグレーアウトして有効にできない'},
      {en:'If “display over other apps” or another permission toggle is greyed out, Android has locked restricted settings for LilyBloom because it was installed from an APK outside the Play Store. Unlock them once: Settings → Apps → LilyBloom Music → three-dot menu at the top right → Allow restricted settings → confirm with PIN, fingerprint, or password. Then go back and enable the permission. Menu wording and placement vary by brand and Android version; if the three dots are missing, check the App info page after trying the blocked toggle once. This is normal Android protection for sideloaded apps, not a LilyBloom bug, and it is only needed once per install.',id:'Kalau toggle “tampil di atas aplikasi lain” atau izin lain abu-abu, Android mengunci setelan terbatas buat LilyBloom karena diinstall dari APK di luar Play Store. Buka kuncinya sekali: Pengaturan → Aplikasi → LilyBloom Music → menu titik tiga di kanan atas → Izinkan setelan terbatas (Allow restricted settings) → konfirmasi pakai PIN, sidik jari, atau kata sandi. Lalu kembali dan nyalakan izinnya. Kata-kata menu dan posisinya beda tergantung merek dan versi Android; kalau titik tiga tidak ada, cek halaman Info aplikasi setelah mencoba toggle yang diblokir sekali. Ini perlindungan normal Android buat aplikasi sideload, bukan bug LilyBloom, dan cukup sekali per install.',ja:'「他のアプリの上に表示」などの権限トグルがグレーアウトしている場合、Play Store外のAPKからインストールされたため、AndroidがLilyBloomの制限付き設定をロックしています。一度だけ解除してください: 設定 → アプリ → LilyBloom Music → 右上の三点メニュー → 制限付き設定を許可 → PIN・指紋・パスワードで確認。その後戻って権限を有効にします。文言と場所はメーカーとAndroidバージョンで異なります。三点メニューがなければ、ブロックされたトグルを一度試した後にアプリ情報ページを確認してください。これはサイドロードアプリに対する通常のAndroid保護で、LilyBloomのバグではなく、インストールごとに一度だけ必要です。'},
      {en:[],id:[],ja:[]}),
    S({en:'Floating Lyrics or Dynamic Island does not appear',id:'Floating Lyrics atau Dynamic Island tidak muncul',ja:'フローティング歌詞やDynamic Islandが出ない'},
      {en:'Both need the “display over other apps” permission, and their toggle turned on in Settings. If the island capsule shows but cannot be touched, recalibrate its position, a capsule parked half off-screen or under the status bar swallows touches. The expanded card always opens below the status bar; if yours touches the top, update the app.',id:'Keduanya butuh izin “tampil di atas aplikasi lain”, dan toggle-nya dinyalakan di Pengaturan. Kalau kapsul island tampil tapi tidak bisa disentuh, kalibrasi ulang posisinya, kapsul yang parkir separuh keluar layar atau di bawah status bar menelan sentuhan. Kartu terbuka selalu membuka di bawah status bar; kalau punyamu menyentuh atas, update aplikasinya.',ja:'どちらも「他のアプリの上に表示」権限と、設定でのトグルONが必要です。カプセルが見えるのに触れない場合は位置を再調整してください。画面外やステータスバー下に半分隠れたカプセルはタッチを吸います。展開カードは常にステータスバーの下に開きます。上に触れる場合はアプリを更新してください。'},
      {en:['System notification icons above the mini capsule are an Android layer limit, explained in the Dynamic Island section, not something a setting can remove.'],
       id:['Ikon notifikasi sistem di atas mini capsule adalah batas layer Android, dijelaskan di bagian Dynamic Island, bukan sesuatu yang bisa dihapus pengaturan.'],
       ja:['ミニカプセルの上のシステム通知アイコンはAndroidのレイヤー制限です。Dynamic Islandの節で説明したとおり、設定では消せません。']}),
    S({en:'Ambient does not show on the lock screen',id:'Ambient tidak tampil di lock screen',ja:'ロック画面にアンビエントが出ない'},
      {en:'Ambient needs notifications allowed, its channel at high importance, and full-screen display permission. If the channel was set to silent or low, Android will not wake the screen for it, raise the channel importance in system notification settings for LilyBloom.',id:'Ambient butuh notifikasi diizinkan, channel-nya importance tinggi, dan izin tampilan fullscreen. Kalau channel diatur senyap atau rendah, Android tidak akan membangunkan layar untuknya, naikkan importance channel di pengaturan notifikasi sistem untuk LilyBloom.',ja:'アンビエントには通知許可、チャンネルの高重要度、全画面表示権限が必要です。チャンネルが無音や低に設定されているとAndroidは画面を起こしません。システムの通知設定でLilyBloomのチャンネル重要度を上げてください。'},
      {en:[],id:[],ja:[]}),
    S({en:'Lyrics are wrong, late, or missing',id:'Lirik salah, telat, atau kosong',ja:'歌詞が違う・遅れる・ない'},
      {en:'Switch the lyrics provider in the player, sources differ per song, and the choice sticks to that song. Check your connection for missing lyrics; cached songs keep their lyrics offline. In Floating Lyrics, timing follows the same source as the player, so fix it once in the player.',id:'Ganti provider lirik di player, sumber berbeda per lagu, dan pilihan menempel ke lagu itu. Cek koneksi untuk lirik kosong; lagu cache menyimpan liriknya offline. Di Floating Lyrics, timing mengikuti sumber yang sama dengan player, jadi perbaiki sekali di player.',ja:'プレイヤーで歌詞プロバイダーを切り替えてください。ソースは曲ごとに違い、選択はその曲に保存されます。歌詞がない場合は接続を確認。キャッシュ曲はオフラインでも歌詞を保持します。フローティング歌詞のタイミングはプレイヤーと同じソースなので、プレイヤーで一度直せば済みます。'},
      {en:[],id:[],ja:[]}),
    S({en:'Exports are huge or the preview lags',id:'Ekspor raksasa atau preview lag',ja:'書き出しが巨大・プレビューが重い'},
      {en:'Lyric-video export already uses about 6 Mbps at 1080p60. For smaller files lower frame rate first (30 fps), then resolution. GIFs are always heavier than video for the same length, shorten them. Code preview lag on weak phones does not affect the exported file, which is rendered frame by frame.',id:'Ekspor video lirik sudah memakai sekitar 6 Mbps di 1080p60. Buat file lebih kecil turunkan frame rate dulu (30 fps), baru resolusi. GIF selalu lebih berat dari video untuk durasi sama, pendekkan. Lag preview Code di HP lemah tidak memengaruhi file ekspor, yang dirender frame demi frame.',ja:'歌詞動画の書き出しは1080p60で約6Mbpsです。小さくするにはまずフレームレート（30fps）、次に解像度を下げてください。GIFは同じ長さの動画より常に重いので短く。弱いスマホでのCodeプレビューの重さは、フレームごとにレンダリングされる書き出しファイルには影響しません。'},
      {en:[],id:[],ja:[]}),
    S({en:'Wrong APK architecture',id:'Arsitektur APK salah',ja:'APKのアーキテクチャが違う'},
      {en:'“App not installed” or an immediate crash on open usually means the wrong architecture. Install the 64-bit build, or Universal if unsure, over the top, data is kept when the signature matches.',id:'“Aplikasi tidak terinstall” atau langsung crash saat dibuka biasanya berarti arsitektur salah. Install build 64-bit, atau Universal kalau ragu, menimpa yang ada, data tetap kalau signature cocok.',ja:'「アプリがインストールされていません」や起動直後のクラッシュは、たいていアーキテクチャ違いです。64ビット版、迷ったらUniversalを上書きインストールしてください。署名が一致すればデータは残ります。'},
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
      {en:['**Is it free?** Yes, free and open source, no ads, no paywall, no gated features.','**Why is it not on the Play Store?** Direct GitHub releases keep updates fast and the app exactly as built.','**Does it need an account?** Only your YouTube Music sign-in for streaming. Local files and downloads work without one.','**Can it play Spotify?** No. Spotify playlists can be imported and matched to YouTube Music; playback is YouTube Music, downloads, cache, and local files.','**iPhone or desktop?** Android only.'],
       id:['**Gratis?** Ya, gratis dan open source, tanpa iklan, tanpa paywall, tanpa fitur terkunci.','**Kenapa tidak di Play Store?** Rilis GitHub langsung membuat update cepat dan aplikasi persis seperti dibangun.','**Butuh akun?** Hanya masuk YouTube Music untuk streaming. File lokal dan unduhan jalan tanpanya.','**Bisa putar Spotify?** Tidak. Playlist Spotify bisa diimpor dan dicocokkan ke YouTube Music; pemutaran dari YouTube Music, unduhan, cache, dan file lokal.','**iPhone atau desktop?** Khusus Android.'],
       ja:['**無料ですか？** はい。無料でオープンソース、広告も課金も機能制限もありません。','**なぜPlay Storeにないのですか？** GitHub直接リリースで更新が速く、ビルドそのままを届けられるためです。','**アカウントは必要ですか？** ストリーミング用のYouTube Musicログインだけです。ローカルファイルとダウンロードはなしでも使えます。','**Spotifyを再生できますか？** いいえ。SpotifyプレイリストはインポートしてYouTube Musicにマッチできます。再生はYouTube Music、ダウンロード、キャッシュ、ローカルファイルです。','**iPhoneやデスクトップは？** Android専用です。']}),
    S({en:'Privacy',id:'Privasi',ja:'プライバシー'},
      {en:'LilyBloom has no analytics account of its own and does not sell data. Streaming, sign-in, lyrics, and recognition talk to their respective services only to do their job. The microphone listens only during Recognize, and overlays draw only while their features are on.',id:'LilyBloom tidak punya akun analitik sendiri dan tidak menjual data. Streaming, masuk, lirik, dan pengenalan berbicara ke layanan masing-masing hanya untuk menjalankan tugasnya. Mikrofon mendengarkan hanya selama Kenali lagu, dan overlay menggambar hanya saat fiturnya nyala.',ja:'LilyBloomには独自のアナリティクスアカウントがなく、データを販売しません。ストリーミング、ログイン、歌詞、認識は、それぞれの仕事のために各サービスと通信するだけです。マイクは認識中だけ、オーバーレイは機能ONの間だけ描画します。'},
      {en:[],id:[],ja:[]}),
    S({en:'License and credits',id:'Lisensi dan kredit',ja:'ライセンスとクレジット'},
      {en:'LilyBloom Music is an open-source fork in the BitChord and Mornye lineage, distributed under GPL-3.0 with upstream credit kept visible. Thank you to our tester, who tested on real devices, reported issues with care, and contributed ideas that helped shape the app.',id:'LilyBloom Music adalah fork open source dari garis BitChord dan Mornye, didistribusikan di bawah GPL-3.0 dengan kredit upstream tetap terlihat. Terima kasih kepada tester kami, yang menguji di perangkat nyata, melaporkan kendala dengan teliti, dan memberikan ide yang membantu membentuk aplikasi ini.',ja:'LilyBloom MusicはBitChordとMornyeの系譜のオープンソースフォークで、GPL-3.0で配布され、上流クレジットを明記しています。実機でテストし、丁寧に問題を報告し、アプリを形作るアイデアをくれたテスターに感謝します。'},
      {en:[],id:[],ja:[]}),
    S({en:'Report a bug or request a feature',id:'Lapor bug atau minta fitur',ja:'バグ報告・機能リクエスト'},
      {en:'Open an issue on GitHub with your phone model, Android version, LilyBloom version, and the steps that trigger the problem. A screen recording of the exact moment helps more than a paragraph. Feature requests are welcome, they join a backlog and ship when they are ready, not on a promised date.',id:'Buka issue di GitHub dengan model HP, versi Android, versi LilyBloom, dan langkah yang memicu masalah. Rekaman layar momen persisnya lebih membantu daripada satu paragraf. Permintaan fitur diterima, masuk backlog dan rilis saat siap, bukan di tanggal yang dijanjikan.',ja:'GitHubでIssueを開き、スマホの機種、Androidバージョン、LilyBloomバージョン、再現手順を書いてください。その瞬間の画面録画は文章より役立ちます。機能リクエストも歓迎します。バックログに入り、準備ができたら出荷されます。約束した日付ではありません。'},
      {en:[],id:[],ja:[]})
  ]
}
];

const DETAILS = {
start: [
 {en:'Why it matters: the architecture must match your processor, or Android refuses the install or the app crashes on open. How: pick 64-bit unless you know your phone is old; Universal always works but is a bigger download. Limit: LilyBloom is Android only, so there is no build for iPhone, desktop, or web.',
  id:'Kenapa penting: arsitektur harus cocok dengan prosesor, atau Android menolak install atau aplikasi crash saat dibuka. Caranya: pilih 64-bit kecuali kamu tahu HP-mu lama; Universal selalu jalan tapi unduhannya lebih besar. Batas: LilyBloom khusus Android, jadi tidak ada build iPhone, desktop, atau web.',
  ja:'なぜ重要か: アーキテクチャがプロセッサに合わないと、Androidがインストールを拒否したり起動時にクラッシュします。方法: 古い端末だと分かっている場合以外は64ビットを。Universalは常に動きますがダウンロードが大きくなります。制限: LilyBloomはAndroid専用で、iPhone・デスクトップ・Web版はありません。'},
 {en:'Why sideloading exists here: LilyBloom is distributed directly from GitHub so releases ship the moment they are ready, exactly as built. How: allow installs only for the browser or file manager you downloaded with, and only for this APK. Limit: a Play Protect scan is normal; a hard block means an old build, replace it, do not force it.',
  id:'Kenapa sideload di sini: LilyBloom didistribusikan langsung dari GitHub biar rilis keluar begitu siap, persis seperti dibangun. Caranya: izinkan install hanya untuk browser atau file manager yang kamu pakai mengunduh, dan hanya untuk APK ini. Batas: pindaian Play Protect normal; blokir keras berarti build lama, ganti, jangan paksa.',
  ja:'なぜ直接インストールなのか: LilyBloomはGitHubから直接配布され、準備ができたらそのまま出荷されます。方法: ダウンロードに使ったブラウザ／ファイルマネージャーにだけ、このAPKのために許可してください。制限: Play Protectのスキャンは正常。完全ブロックは古いビルドの印なので、無理に進めず入れ替えてください。'},
 {en:'Why each permission exists: overlays cannot draw without display-over-apps, ambient cannot wake the screen without full-screen intent, and recognition cannot hear without the microphone. How: grant them when you enable the feature, revoke them in system settings anytime, the feature simply turns off. Limit: LilyBloom never uses Accessibility or a notification listener, so some system layers stay beyond its reach by design.',
  id:'Kenapa tiap izin ada: overlay tidak bisa menggambar tanpa tampil-di-atas-aplikasi, ambient tidak bisa membangunkan layar tanpa full-screen intent, dan pengenalan tidak bisa mendengar tanpa mikrofon. Caranya: berikan saat menyalakan fitur, cabut kapan saja di pengaturan sistem, fiturnya mati begitu saja. Batas: LilyBloom tidak pernah memakai Accessibility atau notification listener, jadi beberapa layer sistem memang di luar jangkauannya.',
  ja:'各権限の理由: オーバーレイは「他のアプリの上に表示」なしでは描けず、アンビエントはフルスクリーンインテントなしでは画面を起こせず、認識はマイクなしでは聞けません。方法: 機能を有効にするときに許可し、システム設定でいつでも取り消せます。その機能が止まるだけです。制限: LilyBloomはAccessibilityも通知リスナーも使わないため、一部のシステムレイヤーには意図的に届きません。'},
 {en:'Why Android does this: powerful permissions like drawing over other apps can be abused by malicious sideloaded apps, so Android greys them out until you personally vouch for the app in system settings. How: Settings → Apps → LilyBloom Music → three-dot menu → Allow restricted settings, confirm with PIN, fingerprint, or password, then enable the permission. Limits: wording and placement vary by brand and Android version, and a fresh reinstall may ask again, it is once per install, not once forever. It does not mean LilyBloom is unsafe; it means Android treats every APK outside the Play Store the same way.',
  id:'Kenapa Android begini: izin kuat seperti menggambar di atas aplikasi lain bisa disalahgunakan aplikasi sideload jahat, jadi Android membuatnya abu-abu sampai kamu sendiri menjamin aplikasinya di pengaturan sistem. Caranya: Pengaturan → Aplikasi → LilyBloom Music → menu titik tiga → Izinkan setelan terbatas, konfirmasi pakai PIN, sidik jari, atau kata sandi, lalu nyalakan izinnya. Batasan: kata-kata dan posisi menu beda tergantung merek dan versi Android, dan install ulang bisa meminta lagi, sekali per install, bukan sekali selamanya. Ini bukan berarti LilyBloom tidak aman; Android memperlakukan semua APK di luar Play Store dengan cara yang sama.',
  ja:'Androidがこうする理由: 他のアプリの上に描画するような強力な権限は、悪意あるサイドロードアプリに悪用され得るため、システム設定であなた自身がアプリを保証するまでグレーアウトされます。方法: 設定 → アプリ → LilyBloom Music → 三点メニュー → 制限付き設定を許可し、PIN・指紋・パスワードで確認してから権限を有効にします。制限: 文言と場所はメーカーとAndroidバージョンで異なり、再インストールで再度求められる場合があります。一度きりではなく、インストールごとに一度です。LilyBloomが危険という意味ではなく、Play Store外のAPKはすべて同じ扱いです。'},
 {en:'Why sign in: YouTube Music streaming, your playlists, and likes live on that account. How: sign in once; local files and downloads keep working signed out. Limit: updates keep your data only when the signing key matches, which is why updating from the official release matters.',
  id:'Kenapa masuk: streaming YouTube Music, playlist, dan sukamu hidup di akun itu. Caranya: masuk sekali; file lokal dan unduhan tetap jalan tanpa masuk. Batas: update menjaga datamu hanya kalau signing key cocok, makanya update dari rilis resmi itu penting.',
  ja:'ログインの理由: YouTube Musicのストリーミング、プレイリスト、いいねはそのアカウントにあります。方法: 一度ログインすればOK。ローカルファイルとダウンロードは未ログインでも使えます。制限: 更新でデータが残るのは署名キーが一致する場合だけなので、公式リリースからの更新が重要です。'}
],
player: [
 {en:'What it is for: one place to control playback without hunting through menus. Why vinyl exists: some people love the ritual of a record; artwork view keeps the cover art front and center instead. How: switch views in Appearance, use the three-dot menu for Poster and Lyric video shortcuts. Limit: streaming quality follows the source; downloads and cache are what make offline reliable.',
  id:'Buat apa: satu tempat mengontrol pemutaran tanpa berburu menu. Kenapa vinyl ada: sebagian orang suka ritual piringan hitam; tampilan artwork menaruh sampul di depan. Caranya: ganti tampilan di Penampilan, pakai menu titik tiga buat pintasan Poster dan Video lirik. Batas: kualitas streaming mengikuti sumber; unduhan dan cache yang membuat offline bisa diandalkan.',
  ja:'何のためか: メニューを探さずに再生を操作する場所です。レコード表示がある理由は、その儀式感が好きな人がいるから。アートワーク表示はジャケットを前面に置きます。方法: 外観で切り替え、三点メニューからポスターと歌詞動画へ。制限: ストリーミング品質はソース次第。オフラインの信頼性はダウンロードとキャッシュが担います。'},
 {en:'What it is for: following the song, learning it, or understanding it in your language. Why translation sits under the original: you can compare both instead of losing the real words. How: toggle translate or romanization in the lyrics view; switch provider when a source has wrong timing. Limit: lyric quality depends on the source database, obscure songs may only have plain, unsynced text.',
  id:'Buat apa: mengikuti lagu, mempelajarinya, atau memahaminya dalam bahasamu. Kenapa terjemahan di bawah aslinya: kamu bisa membandingkan keduanya tanpa kehilangan kata aslinya. Caranya: nyalakan terjemahan atau romanisasi di tampilan lirik; ganti provider kalau sumber timing-nya salah. Batas: kualitas lirik tergantung database sumber, lagu langka mungkin hanya punya teks biasa tanpa sinkron.',
  ja:'何のためか: 曲を追い、覚え、自分の言語で理解するためです。翻訳が原文の下にある理由は、本物の言葉を失わずに比べられるから。方法: 歌詞画面で翻訳やローマ字を切り替え、タイミングが違うソースはプロバイダーを変更。制限: 歌詞の質はソース次第で、マイナーな曲は同期なしテキストだけの場合があります。'},
 {en:'What it is for: lyrics as a visual performance, not just text. Why so many styles: a ballad and a rap track do not move the same way. How: open the style picker in the player, fullscreen lyrics, floating settings, or lyric-video studio, one choice language everywhere. Limit: heavy styles on very weak phones can cost frames; Default is always the lightest.',
  id:'Buat apa: lirik sebagai pertunjukan visual, bukan cuma teks. Kenapa banyak gaya: balada dan lagu rap tidak bergerak dengan cara sama. Caranya: buka pemilih gaya di player, lirik fullscreen, pengaturan floating, atau studio video lirik, satu bahasa pilihan di mana-mana. Batas: gaya berat di HP sangat lemah bisa makan frame; Default selalu paling ringan.',
  ja:'何のためか: 歌詞をただの文字ではなく視覚的なパフォーマンスにするためです。スタイルが多い理由は、バラードとラップでは動きが違うから。方法: プレイヤー、全画面歌詞、フローティング設定、歌詞動画スタジオのピッカーから。制限: 重いスタイルは弱いスマホでフレームを消費します。Defaultが常に最軽量です。'}
],
overlays: [
 {en:'What it is for: reading lyrics while doing something else, chatting, browsing, gaming, without switching back to the player. Why a bubble: it stays out of the way until you tap it, then the popup carries the full lyric context. How: enable it in Settings, grant overlay permission, tap the lily bubble, resize from the corner. Limit: some games and banking apps block overlays themselves; Android also hides overlays on secure screens.',
  id:'Buat apa: membaca lirik sambil melakukan hal lain, chat, browsing, gaming, tanpa balik ke player. Kenapa bubble: dia minggir sampai kamu ketuk, lalu popup membawa konteks lirik penuh. Caranya: nyalakan di Pengaturan, berikan izin overlay, ketuk bubble lily, resize dari pojok. Batas: sebagian game dan aplikasi bank memblokir overlay sendiri; Android juga menyembunyikan overlay di layar aman.',
  ja:'何のためか: チャットやブラウズ、ゲームをしながら、プレイヤーに戻らず歌詞を読むためです。バブルの理由は、タップするまで邪魔にならず、ポップアップで歌詞の文脈を全部運べるから。方法: 設定で有効化し、オーバーレイ権限を許可してユリのバブルをタップ、角でリサイズ。制限: 一部のゲームや銀行アプリはオーバーレイ自体をブロックし、Androidはセキュア画面で隠します。'},
 {en:'What it is for: phones without a built-in Dynamic Island use LilyBloom custom island around the camera, so music gets a living capsule and an expandable lyric card. Phones that already have a built-in Dynamic Island show playback automatically in the system built-in island, but the downside there is no lyrics and no gradient features, because the system island only shows basic media info. How: enable Dynamic Island in Settings, grant overlay permission, calibrate once to your camera cutout, tap to expand, tap outside to collapse. Limit: system notification icons can still draw above the mini capsule; that status-bar layer belongs to Android and cannot be covered without Accessibility, which LilyBloom does not use.',
  id:'Buat apa: HP tanpa Dynamic Island bawaan memakai island custom LilyBloom mengelilingi kamera, jadi musik dapat kapsul hidup dan kartu lirik yang bisa mengembang. HP yang sudah punya Dynamic Island bawaan menampilkan pemutaran otomatis di island bawaan sistem, tapi kekurangannya di sana tidak ada lirik dan tidak ada fitur gradasi, karena island sistem hanya menampilkan info media dasar. Caranya: nyalakan Dynamic Island di Pengaturan, berikan izin overlay, kalibrasi sekali ke lubang kameramu, ketuk untuk mengembang, ketuk di luar untuk menutup. Batas: ikon notifikasi sistem tetap bisa tampil di atas mini capsule; layer status bar itu milik Android dan tidak bisa ditutup tanpa Accessibility, yang tidak dipakai LilyBloom.',
  ja:'何のためか: Dynamic Island内蔵でないスマホでは、カメラの周りにLilyBloomのカスタムアイランドを使い、音楽に生きているカプセルと展開できる歌詞カードを与えます。Dynamic Island内蔵のスマホでは、再生がシステム内蔵アイランドに自動表示されます。ただし欠点として、システムアイランドは基本的なメディア情報しか表示しないため、そこには歌詞もグラデーション機能もありません。方法: 設定でDynamic Islandを有効化し、オーバーレイ権限を許可して、カメラ穴に一度調整。タップで展開、外タップで閉じます。制限: システム通知アイコンはミニカプセルの上に表示される場合があります。ステータスバーはAndroidのレイヤーで、LilyBloomが使わないAccessibilityなしでは覆えません。'},
 {en:'What it is for: glancing at the lyric the moment the screen wakes, like a lock-screen stage for the song. Why a notification channel: Android only lets high-importance full-screen intents wake the display, so ambient rides that official path instead of Accessibility. How: allow notifications and full-screen display, keep the channel importance high. Limit: aggressive battery savers on some brands can still delay it; whitelist LilyBloom if ambient feels late.',
  id:'Buat apa: melirik lirik begitu layar bangun, seperti panggung lock screen buat lagunya. Kenapa channel notifikasi: Android hanya mengizinkan full-screen intent importance tinggi membangunkan layar, jadi ambient menumpang jalur resmi itu, bukan Accessibility. Caranya: izinkan notifikasi dan tampilan fullscreen, jaga importance channel tetap tinggi. Batas: penghemat baterai agresif di sebagian merek bisa tetap menundanya; whitelist LilyBloom kalau ambient terasa telat.',
  ja:'何のためか: 画面が点いた瞬間に歌詞をちらっと見る、ロック画面のステージです。通知チャンネルの理由は、Androidが高重要度のフルスクリーンインテントにだけ画面を起こさせるため。アンビエントはAccessibilityではなく公式の道を使います。方法: 通知と全画面表示を許可し、チャンネル重要度を高く保つ。制限: 一部メーカーの強いバッテリーセーバーは遅らせる場合があります。遅く感じたらLilyBloomをホワイトリストへ。'},
 {en:'What it is for: controlling music from the home screen without opening anything. Why the vinyl does not spin: a constantly animating widget drains battery and stutters on weak launchers; a still, modern vinyl looks clean and costs nothing. How: add it from the launcher widget picker and resize to 2×2, 4×2, 4×4, or 4×1. Limit: launcher grids differ, so exact spacing follows your launcher.',
  id:'Buat apa: mengontrol musik dari home screen tanpa membuka apa pun. Kenapa vinyl tidak berputar: widget yang terus beranimasi menguras baterai dan patah-patah di launcher lemah; vinyl diam modern terlihat bersih dan tidak makan apa-apa. Caranya: tambahkan dari pemilih widget launcher dan resize ke 2×2, 4×2, 4×4, atau 4×1. Batas: grid launcher berbeda-beda, jadi jarak persisnya mengikuti launcher kamu.',
  ja:'何のためか: 何も開かずにホーム画面から音楽を操作するためです。レコードが回らない理由は、常時アニメーションするウィジェットがバッテリーを食い、弱いランチャーでカクつくから。静止したモダンなレコードはきれいで無駄がありません。方法: ランチャーのウィジェット選択から追加し、2×2、4×2、4×4、4×1にリサイズ。制限: ランチャーのグリッドは様々なので、正確な間隔はランチャー次第です。'}
],
poster: [
 {en:'What it is for: making the kind of song poster people share to stories, your photo, your songs, one composition. Why split layer: without it the card either covers the person or hides behind the whole photo; splitting lets the card live between background and subject, which is what makes it look designed. How: Photo tab for the picture and split layer, Songs for up to five cards, Cards for per-card transforms, Backdrop and Effects to finish. Limit: cutout quality depends on the photo, busy backgrounds and similar colors can confuse the subject detection.',
  id:'Buat apa: membuat poster lagu yang dibagikan orang ke story, fotomu, lagumu, satu komposisi. Kenapa pisah layer: tanpanya kartu menutupi orangnya atau sembunyi di belakang seluruh foto; memisah membuat kartu hidup di antara background dan subjek, itu yang membuatnya terlihat didesain. Caranya: tab Foto buat gambar dan pisah layer, Lagu buat sampai lima kartu, Kartu buat transform per kartu, Latar dan Efek buat finishing. Batas: kualitas cutout tergantung foto, background ramai dan warna mirip bisa membingungkan deteksi subjek.',
  ja:'何のためか: ストーリーに共有されるような曲ポスターを作るためです。あなたの写真、あなたの曲、一つの構図。レイヤー分割の理由は、それなしではカードが人物を覆うか写真全体の後ろに隠れるから。分けることでカードが背景と被写体の間に住み、デザインらしく見えます。方法: 写真タブで画像とレイヤー分割、曲タブで最大5枚、カードタブで個別調整、背景と効果で仕上げ。制限: 切り抜きの質は写真次第で、複雑な背景や似た色は被写体検出を迷わせます。'},
 {en:'Why four formats: image for feeds, video with sound for reels and shorts, GIF where only GIFs are accepted, motion photo for Google Photos. How: the check button opens format, duration, frame rate, and an honest size estimate before you commit. Limit: GIF has no sound and a 256-color palette, so it is always the heaviest and least faithful option; motion photo needs a supporting gallery to move.',
  id:'Kenapa empat format: gambar buat feed, video bersuara buat reels dan shorts, GIF di tempat yang hanya menerima GIF, motion photo buat Google Photos. Caranya: tombol centang membuka format, durasi, frame rate, dan estimasi ukuran jujur sebelum kamu komitmen. Batas: GIF tidak bersuara dan paletnya 256 warna, jadi selalu paling berat dan paling tidak setia; motion photo butuh galeri pendukung untuk bergerak.',
  ja:'4形式の理由: フィードには画像、リールやショートには音付き動画、GIFしか受け付けない場所にはGIF、Googleフォトにはモーションフォト。方法: チェックボタンで形式、長さ、フレームレート、正直なサイズ見積もりを事前に確認。制限: GIFは無音で256色のため常に最も重く再現度も低め。モーションフォトは対応ギャラリーでないと動きません。'}
],
'lyric-video': [
 {en:'What it is for: a shareable vertical video of the exact lines that hit you. Why styles differ: Focus is intimate, Card looks like a player, Code looks like a program, same lyrics, different mood. How: pick lines first, then style, backdrop, and effects; entering the studio resets to Default so yesterday sliders never ruin today video. Limit: audio syncs only to selected lines, so select the chorus if you want the chorus.',
  id:'Buat apa: video vertikal siap bagikan dari baris persis yang mengenaimu. Kenapa gaya berbeda: Fokus intim, Kartu seperti player, Code seperti program, lirik sama, mood berbeda. Caranya: pilih baris dulu, lalu gaya, latar, dan efek; masuk studio mereset ke Default biar slider kemarin tidak merusak video hari ini. Batas: audio hanya sinkron ke baris terpilih, jadi pilih chorus kalau mau chorus.',
  ja:'何のためか: 心に刺さった行そのものの、共有できる縦動画です。スタイルが違う理由は、フォーカスは親密、カードはプレイヤー風、Codeはプログラム風。同じ歌詞でも雰囲気が変わります。方法: まず行を選び、次にスタイル、背景、効果。スタジオに入るとDefaultにリセットされ、昨日のスライダーが今日の動画を壊しません。制限: 音声は選択した行にだけ同期するので、サビが欲しければサビを選んでください。'},
 {en:'Why Code exists: code-editor lyric videos are their own genre, and LilyBloom renders real syntax instead of fake colored text, nested blocks, connected strings, TypeScript identifiers, autocomplete, a cursor that types on the beat of the words. How: choose a language and camera; Flexible moves and flips in 3D while the text itself never mirrors. Limit: preview can lag on weak phones, but export renders frame by frame, so the file stays smooth and precisely timed.',
  id:'Kenapa Code ada: video lirik editor code adalah genre sendiri, dan LilyBloom merender sintaks beneran, bukan teks berwarna palsu, blok bersarang, string menyambung, identifier TypeScript, autocomplete, kursor mengetik mengikuti kata. Caranya: pilih bahasa dan kamera; Fleksibel bergerak dan flip 3D sementara teksnya tidak pernah terbalik. Batas: preview bisa lag di HP lemah, tapi ekspor dirender frame demi frame, jadi file tetap mulus dan tepat waktu.',
  ja:'Codeがある理由: コードエディター風の歌詞動画は独自のジャンルで、LilyBloomは偽の色付きテキストではなく本物の構文を描きます。ネストしたブロック、つながる文字列、TypeScriptの識別子、オートコンプリート、言葉に合わせて打つカーソル。方法: 言語とカメラを選ぶ。フレキシブルは3Dで動き回転しますが、テキスト自体は反転しません。制限: 弱いスマホではプレビューが重い場合がありますが、書き出しはフレームごとなのでファイルは滑らかで正確です。'},
 {en:'Why 6 Mbps: it is the point where 1080p60 text stays sharp without ballooning, about half the size of a naive export. How: keep 1080p60 for quality, drop to 30 fps or 720p for messaging apps. Limit: platforms recompress anyway, so exporting far above this buys size, not visible quality.',
  id:'Kenapa 6 Mbps: itu titik teks 1080p60 tetap tajam tanpa membengkak, kira-kira separuh ukuran ekspor naif. Caranya: pertahankan 1080p60 buat kualitas, turun ke 30 fps atau 720p buat aplikasi chat. Batas: platform mengompres ulang juga, jadi ekspor jauh di atas ini membeli ukuran, bukan kualitas terlihat.',
  ja:'6Mbpsの理由: 1080p60の文字が膨らまずにシャープでいられる点で、素朴な書き出しの約半分のサイズです。方法: 品質には1080p60を保ち、メッセージアプリには30fpsや720pへ。制限: プラットフォームは結局再圧縮するので、それ以上は見える品質ではなくサイズを買うだけです。'}
],
library: [
 {en:'What it is for: everything you own in one place, playlists, downloads, cache, local files, and listening stats. Why cache and downloads are separate: downloads are yours forever, cache is a rolling buffer that makes replay and skipping instant. How: download from the player or album page; local music scans your phone files. Limit: cache size is bounded, so very old cached songsやがてroll out.',
  id:'Buat apa: semua milikmu di satu tempat, playlist, unduhan, cache, file lokal, dan statistik dengar. Kenapa cache dan unduhan terpisah: unduhan milikmu selamanya, cache buffer bergulir yang membuat putar ulang dan skip instan. Caranya: unduh dari player atau halaman album; musik lokal memindai file HP kamu. Batas: ukuran cache terbatas, jadi lagu cache sangat lama akhirnya tergeser keluar.',
  ja:'何のためか: あなたの全てを一か所に。プレイリスト、ダウンロード、キャッシュ、ローカルファイル、再生統計。キャッシュとダウンロードが別の理由は、ダウンロードは永遠にあなたのもので、キャッシュは再生とスキップを瞬時にする循環バッファだから。方法: プレイヤーやアルバムページからダウンロード。ローカル音楽は端末ファイルをスキャンします。制限: キャッシュ容量には上限があり、古い曲はやがて押し出されます。'},
 {en:'What it is for: bringing your Spotify playlists with you instead of rebuilding them by hand. Why matching to YouTube Music: LilyBloom plays YouTube Music, downloads, cache, and local files, Spotify is only the list source, never the player. How: import the playlist, LilyBloom matches each track automatically, then it plays like any other playlist; Canvas appears fullscreen for imported songs that have one. Limit: rare or region-locked tracks may match a different version or not match at all.',
  id:'Buat apa: membawa playlist Spotify kamu, bukan membangunnya ulang manual. Kenapa dicocokkan ke YouTube Music: LilyBloom memutar YouTube Music, unduhan, cache, dan file lokal, Spotify hanya sumber daftar, tidak pernah player-nya. Caranya: impor playlist, LilyBloom mencocokkan tiap trek otomatis, lalu dia berputar seperti playlist lain; Canvas tampil fullscreen buat lagu impor yang punya. Batas: trek langka atau terkunci region bisa cocok ke versi berbeda atau tidak cocok sama sekali.',
  ja:'何のためか: Spotifyプレイリストを手で作り直さずに持ってくるためです。YouTube Musicにマッチする理由は、LilyBloomが再生するのはYouTube Music、ダウンロード、キャッシュ、ローカルファイルで、Spotifyはリストの源でしかないから。方法: プレイリストをインポートすると各トラックが自動マッチし、他のプレイリスト同様に再生できます。Canvasがある曲は全画面表示。制限: 珍しい曲や地域制限の曲は別バージョンにマッチしたり、マッチしない場合があります。'},
 {en:'What each tab is for: Home is your recent listening and streak, Explore is discovery, Radio is endless stations seeded by a song or artist, Search finds anything. How: start Radio from any song menu when you do not know what to play next. Limit: Explore and Radio recommendations follow your YouTube Music account taste.',
  id:'Buat apa tiap tab: Home dengaran terakhir dan streak kamu, Explore penemuan, Radio stasiun tanpa akhir dari lagu atau artis, Search menemukan apa pun. Caranya: mulai Radio dari menu lagu mana pun saat tidak tahu mau putar apa. Batas: rekomendasi Explore dan Radio mengikuti selera akun YouTube Music kamu.',
  ja:'各タブの役割: Homeは最近の再生とストリーク、Exploreは発見、Radioは曲やアーティストから始まる無限ステーション、Searchは何でも探します。方法: 次に何を流すか迷ったら、曲メニューからRadioを開始。制限: ExploreとRadioのおすすめはYouTube Musicアカウントの好みに沿います。'}
],
audio: [
 {en:'What it is for: fixing thin earbuds, boomy rooms, or a song that feels too slow. Why Tone exists beyond bands: tempo and pitch change the song itself, balance fixes lopsided hearing or speakers, sample rate tunes the output path. How: start from a preset, move one band at a time, use percent sliders for tempo and pitch. Limit: extreme settings distort, if it crackles, back off; no equalizer creates frequencies the recording never had.',
  id:'Buat apa: memperbaiki earbud tipis, ruangan boomy, atau lagu yang terasa terlalu lambat. Kenapa Tone ada di luar band: tempo dan pitch mengubah lagunya sendiri, balance memperbaiki pendengaran atau speaker timpang, sample rate menala jalur output. Caranya: mulai dari preset, gerakkan satu band sekali jalan, pakai slider persen buat tempo dan pitch. Batas: pengaturan ekstrem mendistorsi, kalau kresek, mundur; tidak ada equalizer yang menciptakan frekuensi yang tidak pernah ada di rekaman.',
  ja:'何のためか: 薄いイヤホン、響く部屋、遅く感じる曲を直すためです。バンドの先にToneがある理由は、テンポとピッチが曲自体を変え、バランスが偏った聞こえやスピーカーを直し、サンプルレートが出力経路を調整するから。方法: プリセットから始め、バンドは一つずつ、テンポとピッチは％スライダーで。制限: 極端な設定は歪みます。割れたら戻してください。録音にない周波数をイコライザーは作れません。'},
 {en:'Why honesty matters: many players relabel ordinary streams as hi-res. LilyBloom shows the real codec, bitrate, and sample rate so you know what you are actually hearing. How: open the audiophile info from the player. Limit: the panel reports the source; it cannot upgrade a low-bitrate stream.',
  id:'Kenapa kejujuran penting: banyak player melabeli ulang stream biasa sebagai hi-res. LilyBloom menunjukkan codec, bitrate, dan sample rate beneran biar kamu tahu apa yang sebenarnya kamu dengar. Caranya: buka info audiophile dari player. Batas: panel melaporkan sumber; dia tidak bisa menaikkan stream bitrate rendah.',
  ja:'正直さが大事な理由: 多くのプレイヤーは普通のストリームをハイレゾと偽ります。LilyBloomは本物のコーデック、ビットレート、サンプルレートを表示し、実際に何を聞いているか分かります。方法: プレイヤーからオーディオファイル情報を開く。制限: パネルはソースを報告するだけで、低ビットレートを格上げはできません。'},
 {en:'What it is for: naming a song playing around you, cafe, car, a friend phone. How: tap Recognize, hold the phone toward the music for a few seconds, then play, like, or save the result. Limit: loud noise, very quiet music, or obscure recordings can fail; the microphone is used only while recognizing.',
  id:'Buat apa: menamai lagu yang berputar di sekitarmu, kafe, mobil, HP teman. Caranya: ketuk Kenali lagu, arahkan HP ke musik beberapa detik, lalu putar, sukai, atau simpan hasilnya. Batas: noise keras, musik sangat pelan, atau rekaman langka bisa gagal; mikrofon hanya dipakai selama mengenali.',
  ja:'何のためか: カフェ、車、友達のスマホなど、周りで流れている曲の名前を知るためです。方法: 認識をタップし、スマホを音楽に向けて数秒、結果を再生・いいね・保存。制限: 大きな騒音、とても小さい音楽、珍しい録音は失敗する場合があります。マイクは認識中だけ使われます。'}
],
appearance: [
 {en:'Why monochrome: the interface stays calm and neutral so album artwork provides the color, the app never fights your music. How: pick light, AMOLED dark, or system in Appearance; language follows your choice among the built-in translations. Limit: artwork-derived colors vary per song by design.',
  id:'Kenapa monokrom: antarmuka tetap tenang dan netral biar artwork album yang menyediakan warna, aplikasi tidak pernah melawan musikmu. Caranya: pilih terang, gelap AMOLED, atau sistem di Penampilan; bahasa mengikuti pilihanmu di antara terjemahan bawaan. Batas: warna turunan artwork berbeda per lagu memang disengaja.',
  ja:'モノクロの理由: インターフェースは落ち着いて中立に保ち、色はアルバムアートワークが担います。アプリが音楽と喧嘩することはありません。方法: 外観でライト、AMOLEDダーク、システムを選択。言語は内蔵翻訳から選べます。制限: アートワーク由来の色は曲ごとに変わるのが仕様です。'},
 {en:'What it is for: making the home screen yours, your name, your icon. Why a pinned shortcut: Android forbids apps from renaming their real launcher entry, so the custom identity lives as a shortcut while the original stays in the drawer. How: set name and icon in Settings, confirm the pin prompt. Limit: some launchers style shortcuts with a small badge; that badge is the launcher, not LilyBloom.',
  id:'Buat apa: membuat home screen punyamu, namamu, ikonmu. Kenapa pintasan tersemat: Android melarang aplikasi mengganti nama entri launcher aslinya, jadi identitas custom hidup sebagai pintasan sementara aslinya tetap di drawer. Caranya: atur nama dan ikon di Pengaturan, konfirmasi prompt semat. Batas: sebagian launcher memberi badge kecil ke pintasan; badge itu launcher-nya, bukan LilyBloom.',
  ja:'何のためか: ホーム画面を自分のものにするため。あなたの名前、あなたのアイコン。ピン留めショートカットの理由は、Androidが本物のランチャー項目の改名を禁じているため、カスタム表示はショートカットとして生き、元はドロワーに残ります。方法: 設定で名前とアイコンを設定し、ピン留めを確認。制限: 一部ランチャーはショートカットに小さなバッジを付けます。それはランチャーの仕様で、LilyBloomではありません。'},
 {en:'What it is for: a gentle record of your listening habit, minutes, top songs, and a 9-level daily streak. Why levels: a streak you can grow feels better than a counter that only punishes missing a day. How: just listen; the streak updates from real playback. Limit: stats live on the device and account, so a fresh install starts fresh unless your account history carries over.',
  id:'Buat apa: catatan lembut kebiasaan dengarmu, menit, lagu teratas, dan streak harian 9 level. Kenapa level: streak yang bisa tumbuh terasa lebih baik daripada penghitung yang hanya menghukum hari terlewat. Caranya: dengarkan saja; streak update dari pemutaran beneran. Batas: statistik hidup di perangkat dan akun, jadi install baru mulai baru kecuali riwayat akunmu terbawa.',
  ja:'何のためか: 再生習慣の優しい記録です。時間、トップ曲、9段階の毎日ストリーク。レベルの理由は、育てられるストリークの方が、休んだ日を罰するだけのカウンターより気持ちいいから。方法: 聞くだけで、実際の再生から更新されます。制限: 統計は端末とアカウントにあるため、新規インストールは、アカウント履歴が引き継がれない限り最初からです。'}
],
troubleshoot: [
 {en:'How to tell scan from block: a scan shows progress and finishes; a block stops you with a warning and no way forward. Why old builds block: they declared Accessibility or a notification listener, which Play Protect treats as high risk. The current release declares neither.',
  id:'Cara membedakan pindaian dan blokir: pindaian menunjukkan progress dan selesai; blokir menghentikanmu dengan peringatan tanpa jalan lanjut. Kenapa build lama diblokir: mereka mendeklarasikan Accessibility atau notification listener, yang Play Protect anggap risiko tinggi. Rilis sekarang tidak mendeklarasikan keduanya.',
  ja:'スキャンとブロックの見分け方: スキャンは進行を表示して終わります。ブロックは警告で止め、先へ進めません。古いビルドがブロックされる理由は、Accessibilityや通知リスナーを宣言し、Play Protectが高リスクとみなすため。現在のリリースはどちらも宣言しません。'},
 {en:'How to tell this apart from a broken toggle: the switch is visible but greyed out, or Android shows a “restricted setting” message when you tap it. Why: sideloaded apps start with restricted settings locked. How: Settings → Apps → LilyBloom Music → three-dot menu at the top right → Allow restricted settings → confirm with PIN, fingerprint, or password, then enable overlay or the permission you needed. If the three dots are missing, try the blocked toggle once and re-check the App info page, some brands only reveal the option afterwards. Limits: once per install; reinstalling may require unlocking again.',
  id:'Cara membedakannya dari toggle rusak: switch-nya terlihat tapi abu-abu, atau Android menampilkan pesan “setelan terbatas” saat diketuk. Kenapa: aplikasi sideload mulai dengan setelan terbatas terkunci. Caranya: Pengaturan → Aplikasi → LilyBloom Music → menu titik tiga di kanan atas → Izinkan setelan terbatas → konfirmasi pakai PIN, sidik jari, atau kata sandi, lalu nyalakan overlay atau izin yang dibutuhkan. Kalau titik tiga tidak ada, coba toggle yang diblokir sekali lalu cek lagi halaman Info aplikasi, sebagian merek baru menampilkan opsinya setelah itu. Batasan: sekali per install; install ulang bisa perlu buka kunci lagi.',
  ja:'壊れたトグルとの見分け方: スイッチは見えるがグレーアウトしているか、タップすると「制限付き設定」のメッセージが出ます。理由: サイドロードアプリは制限付き設定がロックされた状態で始まります。方法: 設定 → アプリ → LilyBloom Music → 右上の三点メニュー → 制限付き設定を許可 → PIN・指紋・パスワードで確認し、オーバーレイなど必要な権限を有効にします。三点メニューがなければ、ブロックされたトグルを一度試してアプリ情報ページを再確認してください。後から選択肢が出るメーカーもあります。制限: インストールごとに一度。再インストールでは再度解除が必要な場合があります。'},
 {en:'Order to try: toggle on, overlay permission granted, calibration centered on the camera, then update the app. Why calibration matters: the capsule is a real window, if it sits half off-screen, touches land on nothing. Limit: secure screens and some games hide all overlays by system rule.',
  id:'Urutan mencoba: toggle nyala, izin overlay diberikan, kalibrasi terpusat di kamera, lalu update aplikasi. Kenapa kalibrasi penting: kapsul adalah window beneran, kalau duduk separuh keluar layar, sentuhan mendarat di kehampaan. Batas: layar aman dan sebagian game menyembunyikan semua overlay karena aturan sistem.',
  ja:'試す順番: トグルON、オーバーレイ権限許可、カメラ中心への調整、そしてアプリ更新。調整が大事な理由は、カプセルが本物のウィンドウだから。半分画面外だとタッチが何にも当たりません。制限: セキュア画面や一部ゲームはシステム規則で全オーバーレイを隠します。'},
 {en:'Why channel importance decides: Android treats low-importance notifications as silent background noise and will not wake the screen for them, no matter what the app wants. How: system Settings, Apps, LilyBloom, Notifications, allow, and set the ambient channel to high. Limit: brand battery savers can still override; whitelist the app.',
  id:'Kenapa importance channel menentukan: Android memperlakukan notifikasi importance rendah sebagai noise latar senyap dan tidak akan membangunkan layar untuknya, apa pun maunya aplikasi. Caranya: Pengaturan sistem, Aplikasi, LilyBloom, Notifikasi, izinkan, dan atur channel ambient ke tinggi. Batas: penghemat baterai merek bisa tetap menimpa; whitelist aplikasinya.',
  ja:'チャンネル重要度が決める理由: Androidは低重要度の通知を無音の背景ノイズとして扱い、アプリが望んでも画面を起こしません。方法: システム設定→アプリ→LilyBloom→通知で許可し、アンビエントチャンネルを高に。制限: メーカーのバッテリーセーバーが上書きする場合があるので、アプリをホワイトリストへ。'},
 {en:'Why providers differ: each lyrics database syncs differently, and some songs are only in one of them. How: change provider in the player once; floating and ambient follow the same source and timing. Limit: if every source lacks synced lyrics for a song, LilyBloom shows plain text rather than faking timing.',
  id:'Kenapa provider berbeda: tiap database lirik sinkron dengan cara berbeda, dan sebagian lagu hanya ada di salah satunya. Caranya: ganti provider di player sekali; floating dan ambient mengikuti sumber dan timing yang sama. Batas: kalau semua sumber tidak punya lirik sinkron buat lagu itu, LilyBloom menampilkan teks biasa daripada memalsukan timing.',
  ja:'プロバイダーが違う理由: 歌詞データベースごとに同期の仕方が違い、一部の曲はどれか一つにしかありません。方法: プレイヤーで一度プロバイダーを変えれば、フローティングとアンビエントも同じソースとタイミングに従います。制限: 全ソースに同期歌詞がない曲では、タイミングを偽らずプレーンテキストを表示します。'},
 {en:'Why frame rate first: halving fps nearly halves video size with little visible loss for lyric content, while resolution cuts text sharpness. GIF is the exception, it stores frames inefficiently, so short GIFs only. Preview lag never reaches the exported file.',
  id:'Kenapa frame rate dulu: memotong fps separuh hampir memotong ukuran video separuh dengan kehilangan terlihat kecil buat konten lirik, sementara resolusi memotong ketajaman teks. GIF pengecualian, dia menyimpan frame tidak efisien, jadi GIF pendek saja. Lag preview tidak pernah sampai ke file ekspor.',
  ja:'フレームレートが先の理由: fpsを半分にすると、歌詞コンテンツでは見た目の損失が小さいまま動画サイズがほぼ半分になります。解像度は文字のシャープさを削ります。GIFは例外でフレーム保存が非効率なので短く。プレビューの重さが書き出しファイルに届くことはありません。'},
 {en:'How to check: most phones from the last decade are arm64. If unsure, Universal installs everywhere at the cost of size. Why data survives: same package and signature means Android treats it as an update, not a new app.',
  id:'Cara mengecek: kebanyakan HP sepuluh tahun terakhir arm64. Kalau ragu, Universal install di mana-mana dengan ongkos ukuran. Kenapa data selamat: paket dan signature sama berarti Android memperlakukannya sebagai update, bukan aplikasi baru.',
  ja:'確認方法: 過去10年のスマホはほぼarm64です。迷ったらUniversalがどこでも入りますがサイズが大きくなります。データが残る理由は、パッケージと署名が同じならAndroidが新規ではなく更新として扱うためです。'}
],
faq: [
 {en:'The short version: free, open source, Android only, YouTube Music for streaming, Spotify only as an import list. Everything else in this wiki is the long version of those five facts.',
  id:'Versi singkatnya: gratis, open source, khusus Android, YouTube Music buat streaming, Spotify hanya sebagai daftar impor. Semua isi wiki ini adalah versi panjang dari lima fakta itu.',
  ja:'短く言うと: 無料、オープンソース、Android専用、ストリーミングはYouTube Music、Spotifyはインポートリストのみ。このWikiの全ては、その5つの事実の長い版です。'},
 {en:'Why no Accessibility matters for privacy: an Accessibility service can read screen content across apps; LilyBloom deliberately builds overlays and ambient without it, so the app cannot see what you do in other apps. Microphone and overlay access exist only while their features run.',
  id:'Kenapa tanpa Accessibility penting buat privasi: Accessibility service bisa membaca isi layar lintas aplikasi; LilyBloom sengaja membangun overlay dan ambient tanpanya, jadi aplikasi tidak bisa melihat apa yang kamu lakukan di aplikasi lain. Akses mikrofon dan overlay hanya ada selama fiturnya jalan.',
  ja:'Accessibilityなしがプライバシーに大事な理由: Accessibilityサービスはアプリをまたいで画面内容を読めます。LilyBloomは意図的にそれなしでオーバーレイとアンビエントを作るため、他のアプリでの行動は見えません。マイクとオーバーレイのアクセスは機能が動いている間だけです。'},
 {en:'Why GPL-3.0: the code stays open, forks stay open, and upstream BitChord and Mornye credit stays visible, the same openness this wiki is written in. Anyone can read, build, and audit the app.',
  id:'Kenapa GPL-3.0: kode tetap terbuka, fork tetap terbuka, dan kredit upstream BitChord dan Mornye tetap terlihat, keterbukaan yang sama dengan wiki ini ditulis. Siapa pun bisa membaca, membangun, dan mengaudit aplikasinya.',
  ja:'GPL-3.0の理由: コードは開かれたまま、フォークも開かれたまま、上流のBitChordとMornyeへのクレジットも明記されます。このWikiが書かれているのと同じ開放性です。誰でもアプリを読み、ビルドし、監査できます。'},
 {en:'How to get help fastest: phone model, Android version, LilyBloom version, exact steps, and a screen recording. Why: most bugs are device-specific, and those five things turn a guess into a fix. Feature requests join a backlog and ship when ready.',
  id:'Cara dapat bantuan tercepat: model HP, versi Android, versi LilyBloom, langkah persis, dan rekaman layar. Kenapa: kebanyakan bug spesifik perangkat, dan lima hal itu mengubah tebakan jadi perbaikan. Permintaan fitur masuk backlog dan rilis saat siap.',
  ja:'最速で助けを得る方法: 機種、Androidバージョン、LilyBloomバージョン、正確な手順、画面録画。理由は、ほとんどのバグが端末固有で、その5つが推測を修正に変えるから。機能リクエストはバックログに入り、準備ができたら出荷されます。'}
]
};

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

function sectionText(sec, ch, secIndex) {
  return [t(sec.h), t(sec.b), t(DETAILS[ch?.id]?.[secIndex] || ''), ...(sec.items[language] || sec.items.en || [])].join(' ').toLowerCase();
}

function render() {
  const ui = UI[language];
  document.querySelectorAll('[data-ui]').forEach((el) => { el.textContent = ui[el.dataset.ui] || el.textContent; });
  const search = document.querySelector('[data-search]');
  search.placeholder = ui.search;
  search.setAttribute('aria-label', ui.search);
  document.title = language === 'id' ? 'Wiki · LilyBloom Music' : language === 'ja' ? 'Wiki · LilyBloom Music' : 'Wiki · LilyBloom Music';

  const tocHtml = CHAPTERS.map((ch, i) =>
    `<a href="#${ch.id}" data-toc-link="${ch.id}">${String(i + 1).padStart(2, '0')} · ${esc(t(ch.title))}</a>`).join('');
  document.querySelector('[data-toc]').innerHTML = tocHtml;
  document.querySelector('[data-toc-mobile]').innerHTML = tocHtml;

  let matchCount = 0;
  const html = CHAPTERS.map((ch, i) => {
    const sections = ch.sections.map((sec, secIndex) => {
      const visible = !query || sectionText(sec, ch, secIndex).includes(query) || t(ch.title).toLowerCase().includes(query);
      if (visible && query) matchCount += 1;
      const detail = DETAILS[ch.id]?.[secIndex];
      const items = (sec.items[language] || sec.items.en || []).map((item) => `<li>${rich(item)}</li>`).join('');
      return `<section class="wiki-section" ${visible ? '' : 'hidden'}>
        <h3>${esc(t(sec.h))}</h3>
        ${t(sec.b) ? `<p>${rich(t(sec.b))}</p>` : ''}
        ${detail ? `<p class="detail">${rich(t(detail))}</p>` : ''}
        ${items ? `<ul>${items}</ul>` : ''}
      </section>`;
    }).join('');
    const anyVisible = !query || ch.sections.some((sec, i) => sectionText(sec, ch, i).includes(query)) || t(ch.title).toLowerCase().includes(query);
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
