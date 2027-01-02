import '@fontsource-variable/instrument-sans';
import '@fontsource/cormorant-garamond/latin-500.css';
import '@fontsource/cormorant-garamond/latin-500-italic.css';
import '@fontsource/cormorant-garamond/latin-600.css';
import '@fontsource/cormorant-garamond/latin-600-italic.css';
import '@fontsource/ibm-plex-mono/latin-400.css';
import '@fontsource/ibm-plex-mono/latin-500.css';
import 'lenis/dist/lenis.css';
import './styles.css';

import { gsap } from 'gsap';
import { ScrollTrigger } from 'gsap/ScrollTrigger';
import Lenis from 'lenis';
import { animate, hover, press } from 'motion';
import { applyDocumentLanguage, loadLocale, populateLanguageSelects, resolveLanguage, screenshotLanguage } from './i18n.js';

const root = document.documentElement;
const reduceMotion = matchMedia('(prefers-reduced-motion: reduce)');
const finePointer = matchMedia('(hover: hover) and (pointer: fine)');
const systemTheme = matchMedia('(prefers-color-scheme: dark)');
const releaseFallback = 'https://github.com/21xthSerenade/LilyBloom-Music/releases/latest';

const translations = {
  id: {
    'skip':'Lewati ke konten','nav.features':'Fitur','nav.showcase':'Showcase','nav.gallery':'Galeri','nav.download':'Unduh','nav.faq':'FAQ','nav.contact':'Kontak',
    'language.label':'Bahasa','theme.system':'Sistem','theme.light':'Terang','theme.dark':'Gelap',
    'hero.badge':'OPEN SOURCE · PEMUTAR MUSIK ANDROID','hero.sub':'LilyBloom Music adalah tempat yang tenang untuk lagu kesayangan Anda, dengan liquid glass, lirik sinkron, Listen Together, dan video lirik dalam satu player, dalam 22 bahasa.','hero.meta':'Gratis dan open source','hero.island':'Musik dan lirik, tepat di bagian atas.',
    'download.64':'Unduh 64-bit','download.32':'Unduh 32-bit','download.get':'Unduh','download.eyebrow':'UNDUH','download.title1':'Pilih build','download.title2':'untuk ponsel Anda.','download.body':'Sebagian besar ponsel Android saat ini sebaiknya menggunakan 64-bit. Ponsel lama mungkin memerlukan 32-bit.','download.recommended':'Direkomendasikan','download.64body':'Untuk hampir semua ponsel Android saat ini.','download.32body':'Untuk ponsel Android lama yang tidak dapat memasang build 64-bit.','download.other':'Build lainnya','download.x86body':'Untuk perangkat dan emulator tertentu.','download.universalBody':'Build fallback lebih besar untuk arsitektur campuran.','download.notes':'Catatan rilis','download.all':'Semua rilis','info.downloads':'Unduhan','info.size':'Ukuran APK, 64-bit','info.version':'Versi','info.system':'Sistem','info.systemValue':'Android 8.0 atau yang lebih baru','info.languages':'Bahasa','info.languagesValue':'22 bahasa','info.package':'Paket','info.status':'Status',
    'trust.eyebrow':'DIBANGUN TERBUKA','trust.title1':'Tanpa pintu terkunci.','trust.title2':'Hanya musik.','trust.body':'Kode, rilis, dan keputusannya tetap terlihat. Unduh APK langsung dari GitHub Release resmi.','trust.gpl':'Lisensi open source','trust.noGate':'Tanpa feature gate','trust.noGateSub':'Tidak ada yang dikunci di balik pembayaran','trust.release':'Unduhan resmi langsung','trust.latest':'Versi publik saat ini',
    'features.eyebrow':'FITUR','features.title1':'Semua di sekitar lagu,','features.title2':'tetap dekat.','features.body':'Permukaan liquid glass, lirik yang bisa diikuti, room yang tetap sinkron, dan alat mengubah baris favorit jadi sesuatu yang layak dibagikan.',
    'feature.lyrics.title':'Lirik sinkron, baris demi baris','feature.lyrics.body':'Timing karaoke dengan terjemahan dan romanisasi nempel baris asli, plus offset lirik player konvensi LRC, plus mempercepat, minus melambatkan.',
    'feature.floating.title':'Lirik melayang','feature.floating.body':'Baris berjalan tetap terlihat di atas aplikasi lain, dengan seek wavy putih bergerak yang sama seperti player.','feature.replay.title':'Replay, cerita mendengarkan Anda','feature.replay.body':'Statistik mingguan sampai seumur hidup, lagu teratas, pola dengar, dan streak, dengan Replay Stories Bloom Glass, Cover Story, dan Editorial Mono yang jeda di background.',
    'feature.island.title':'Dynamic Island & ambient','feature.island.body':'Pill tenang di atas, Romanization di samping Previous dan Translate di samping Next, lalu kartu lirik penuh saat dibutuhkan.',
    'feature.poster.title':'Studio poster & video lirik','feature.poster.body':'Poster sampai lima kartu, video lirik 18 gaya. Code mengetik dalam 27 bahasa pemrograman, mengisi instrumental dengan ketikan, offset sendiri -5 sampai +5 detik.',
    'feature.library.title':'Library tanpa berantakan','feature.library.body':'Playlist, favorit, unduhan, impor Spotify dengan Canvas, streak, Replay Stories, dan profil custom yang sinkron ke room party.',
    'feature.audio.title':'Equalizer & info audio jujur','feature.audio.body':'Equalizer, Mix Sambung atau Tumpuk 3, 5, 8, atau 12 detik, seek wavy, volume kaca, dan info format jujur.','feature.widget.title':'Widget di layar utama','feature.widget.body':'Widget asli ukuran kotak, lebar, besar, dan pill, dengan konfigurator, vinyl, dan pita kaca.',
    'feature.glass.title':'Glass Stage, terbuka lebar','feature.glass.body':'Putar ponsel Anda menyamping jadi panggung landscape berisi artwork, lirik, antrean, jam, tanggal, baterai, dan caption yang tidak menutupi artwork.',
    'feature.together.title':'Listen Together','feature.together.body':'Room sampai 30 orang di server resmi, antrean sinkron, chat GIF dan motion photo, vote skip, kontrol host dan co-host, profil sinkron.',
    'feature.guess.title':'Tebak Lagu','feature.guess.body':'Ronde Solo ABCDE atau duel balapan pool. Sumbang satu sampai lima lagu, lima hint per game, tanpa mengetik judul, adil di semua bahasa.',
    'showcase.eyebrow':'SHOWCASE','showcase.1.title1':'Player-nya,','showcase.1.title2':'mekar.','showcase.1.body':'Artwork, lirik sinkron, terjemahan, dan kontrol transport berbagi satu layar yang tenang.','showcase.1.tab':'Player',
    'showcase.2.title1':'Lirik yang','showcase.2.title2':'mengikuti Anda.','showcase.2.body':'Lirik melayang tetap terbaca di atas aplikasi lain, lalu kembali menjadi bubble kecil.','showcase.2.tab':'Melayang',
    'showcase.3.title1':'Pill, kartu,','showcase.3.title2':'layar kunci.','showcase.3.body':'Dynamic Island dan lirik ambient membuat lagu tetap hadir tanpa mengambil alih ponsel Anda.','showcase.3.tab':'Island',
    'showcase.4.title1':'Jadikan baris itu','showcase.4.title2':'milik Anda.','showcase.4.body':'Buat poster lagu dan video lirik dari momen yang ingin Anda simpan.','showcase.4.tab':'Studio',
    'gallery.eyebrow':'GALERI KREATIF','gallery.title1':'Lagu menjadi','gallery.title2':'kenangan.','gallery.body':'Poster, motion photo, GIF, dan video lirik dari baris yang menyertai Anda, termasuk Code 27 bahasa pemrograman dengan ketikan instrumental dan offset lirik sendiri.','gallery.poster':'Poster lagu','gallery.motion':'Motion photo','gallery.video':'Video lirik','gallery.photo':'Poster foto',
    'open.eyebrow':'OPEN SOURCE','open.title1':'Kode terbuka.','open.title2':'Kredit jujur.','open.body':'LilyBloom Music dikembangkan secara publik dengan GPL-3.0. Fitur tidak dikunci di balik paywall, dan setiap APK berasal dari GitHub Release resmi.','open.item1':'Kode sumber dan riwayat rilis publik','open.item2':'Tanpa feature gate atau unlock berbayar','open.item3':'Unduhan APK langsung dari GitHub','open.item4':'BitChord dan Mornye dikreditkan sebagai proyek upstream','open.source':'Lihat kode','open.license':'Baca lisensi',
    'install.1title':'Unduh APK-nya','install.1body':'Pilih 64-bit kecuali ponsel Anda sudah lama.','install.2title':'Izinkan instalasi','install.2body':'Jika Android meminta, izinkan instalasi dari browser.','install.3title':'Buka LilyBloom','install.3body':'Masuk jika mau, atau langsung mulai mendengarkan.',
    'faq.title1':'Pertanyaan,','faq.title2':'dijawab apa adanya.','faq.body':'Apabila Anda masih mengalami kendala, silakan buka issue di GitHub dan sertakan model ponsel serta versi Android Anda.',
    'faq.1q':'APK mana yang harus kuunduh?','faq.1a':'Pilih 64-bit untuk hampir semua ponsel Android saat ini. Gunakan 32-bit hanya untuk ponsel lama. x86_64 untuk perangkat atau emulator tertentu, dan Universal adalah fallback yang lebih besar.',
    'faq.2q':'Android versi berapa yang kubutuhkan?','faq.2a':'Periksa catatan GitHub Release terbaru untuk versi Android minimum saat ini sebelum memasang.',
    'faq.3q':'Kenapa LilyBloom tidak ada di Play Store?','faq.3a':'LilyBloom dibagikan langsung lewat GitHub Releases supaya build tetap terbuka, bisa diperiksa, dan tersedia tanpa gate toko aplikasi.',
    'faq.4q':'Benar-benar open source?','faq.4a':'Ya. LilyBloom Music berlisensi GPL-3.0, dengan BitChord dan Mornye dikreditkan sebagai proyek upstream.',
    'faq.5q':'Bagaimana cara update-nya?','faq.5a':'Build publik baru diterbitkan di GitHub Releases. Unduh build arsitektur yang sama dan pasang di atas versi sebelumnya.',
    'faq.6q':'Kenapa lirik melayang dan Dynamic Island butuh izin overlay?','faq.6a':'Android mewajibkan izin “tampil di atas aplikasi lain” sebelum LilyBloom bisa menggambar lirik atau island di atas aplikasi lain. Fitur dan izin tersebut dapat dinonaktifkan kapan saja.',
    'faq.7q':'Ada fitur yang dikunci di balik pembayaran?','faq.7a':'Tidak. LilyBloom tidak punya feature gate. Build publik adalah build penuh.',
    'contact.eyebrow':'KONTAK & KREDIT','contact.title1':'Dibuat oleh manusia,','contact.title2':'diuji dengan hati-hati.','contact.developer':'DEVELOPER','contact.bio':'Developer Android dan peneliti keamanan. Maintainer open source.','contact.issues':'Laporkan bug atau minta fitur',
    'support.eyebrow':'DUKUNGAN','support.title':'Bantu LilyBloom terus mekar.','support.body':'LilyBloom gratis dan open source, tanpa fitur yang dikunci. Apabila aplikasi ini menemani lagu-lagu Anda, Anda dapat mendukung pengembangannya dengan secangkir kopi. Setiap dukungan memberi waktu untuk perbaikan dan fitur baru.','support.kofi':'Dukungan internasional','support.trakteer':'Indonesia, QRIS dan e-wallet','support.sponsors':'Bulanan atau sekali, internasional','thanks.eyebrow':'TERIMA KASIH KHUSUS','thanks.title':'Untuk tester kami.','thanks.body':'Terima kasih telah menguji LilyBloom di perangkat nyata, melaporkan kendala dengan teliti, dan memberikan ide yang membantu membentuk aplikasi ini.',
    'upstream.eyebrow':'KREDIT UPSTREAM','upstream.body':'LilyBloom Music adalah fork open source dalam garis BitChord dan Mornye, dibagikan dengan GPL-3.0 dan kredit upstream yang tetap terlihat.',
    'closing.body':'Unduh build publiknya, ikuti liriknya, dan jadikan lagu berikutnya milik Anda.','footer.line':'Pemutar musik Android open source · GPL-3.0',
    'feature.liquid.title':'Liquid glass & aurora','feature.liquid.body':'Liquid glass Prismal untuk bottom bar, dialog, menu, dan slider, kurangi blur per permukaan, aurora lebih kalem yang drift-nya bisa dimatikan.','faq.8q':'Listen Together muat berapa orang?','faq.8a':'Sampai 30 orang per room di server resmi. Party tidak dibatasi, room sampai 12 jam, berpindah aplikasi tidak akan mengeluarkan Anda.','faq.9q':'Offset lirik plus dan minus artinya apa?','faq.9a':'Player dan video lirik sama-sama konvensi LRC. Plus mempercepat lirik, minus melambatkan. Offset video lirik -5 sampai +5 detik langkah 0,1 detik, terpisah dari player.','faq.10q':'LilyBloom bisa berapa bahasa?','faq.10a':'Total 22 bahasa, dengan Bantuan dan FAQ formal di aplikasi. Lirik menjaga timestamp sumber, terjemahan dan romanisasi nempel baris asli.','mock.track':'Taman Tengah Malam','mock.artist':'Sesi LilyBloom','mock.lyric1':'tinggallah di tempat bunga tenang tumbuh','mock.lyric2':'suaramu sedang pulang','mock.lyric3':'dalam setiap warna malam','mock.lyric4':'dan setiap kelopak mengenal namamu','mock.homeSub':'Selamat malam','mock.search':'Cari lagu, artis, album','mock.continue':'LANJUTKAN MENDENGARKAN','mock.island':'Sedang diputar','mock.translate':'Terjemahkan','mock.romanize':'Romanisasi','mock.photo':'Foto','mock.song':'Lagu','mock.card':'Kartu','mock.effect':'Efek','mock.library':'Library','mock.version':'Versi','mock.license':'Lisensi','mock.upstream':'Upstream','mock.build':'Build','mock.source':'Sumber','mock.open':'Buka'
  },
  ja: {
    'skip':'コンテンツへ移動','nav.features':'機能','nav.showcase':'ショーケース','nav.gallery':'ギャラリー','nav.download':'ダウンロード','nav.faq':'FAQ','nav.contact':'連絡先',
    'language.label':'言語','theme.system':'システム','theme.light':'ライト','theme.dark':'ダーク',
    'hero.badge':'オープンソース · Android音楽プレイヤー','hero.sub':'LilyBloom Musicは、大切な曲のための静かな場所。リキッドグラス、同期歌詞、Listen Together、歌詞動画をひとつのプレイヤーに、22言語で。','hero.meta':'無料・オープンソース','hero.island':'音楽と歌詞を画面上部に。',
    'download.64':'64-bitをダウンロード','download.32':'32-bitをダウンロード','download.get':'ダウンロード','download.eyebrow':'ダウンロード','download.title1':'あなたのスマホに合う','download.title2':'ビルドを選ぶ。','download.body':'現在のAndroidスマホの多くは64-bitがおすすめです。古いスマホでは32-bitが必要な場合があります。','download.recommended':'おすすめ','download.64body':'現在のAndroidスマホのほぼすべてに対応します。','download.32body':'64-bitビルドをインストールできない古いAndroidスマホ向けです。','download.other':'その他のビルド','download.x86body':'特定のデバイスやエミュレーター向けです。','download.universalBody':'複数アーキテクチャ向けの大きなフォールバックビルドです。','download.notes':'リリースノート','download.all':'すべてのリリース','info.downloads':'ダウンロード数','info.size':'APKサイズ、64-bit','info.version':'バージョン','info.system':'システム','info.systemValue':'Android 8.0以降','info.languages':'言語','info.languagesValue':'22言語','info.package':'パッケージ','info.status':'ステータス',
    'trust.eyebrow':'オープンに開発','trust.title1':'閉ざされた扉なし。','trust.title2':'音楽だけ。','trust.body':'コード、リリース、決定は公開されています。APKは公式GitHub Releaseから直接ダウンロードできます。','trust.gpl':'オープンソースライセンス','trust.noGate':'機能制限なし','trust.noGateSub':'支払いの向こうに隠されたものはありません','trust.release':'公式直接ダウンロード','trust.latest':'現在の公開バージョン',
    'features.eyebrow':'機能','features.title1':'曲のまわりのすべてを、','features.title2':'近くに。','features.body':'リキッドグラスの表面、追いやすい歌詞、同期するルーム、お気に入りの一行を共有できる形にする道具。',
    'feature.lyrics.title':'一行ずつ同期する歌詞','feature.lyrics.body':'翻訳とローマ字が原文に付くカラオケタイミング。プレイヤーの歌詞オフセットはLRC方式で、プラスで早く、マイナスで遅くなります。',
    'feature.floating.title':'フローティング歌詞','feature.floating.body':'他のアプリの上でも現在の行が見え、プレイヤーと同じ白い波型シークバーが動きます。','feature.replay.title':'Replay、あなたの再生ストーリー','feature.replay.body':'週間から生涯までの統計、トップ曲、再生パターン、ストリーク。Bloom Glass、Cover Story、Editorial MonoのReplay Storiesはバックグラウンドで止まります。',
    'feature.island.title':'Dynamic Islandとアンビエント','feature.island.body':'上部の静かなピル。Previousの横にローマ字、Nextの横に翻訳。必要なときは大きな歌詞カード。',
    'feature.poster.title':'ポスター＆歌詞動画スタジオ','feature.poster.body':'最大5枚のポスターと18スタイルの歌詞動画。Codeは27のプログラミング言語でタイプし、インストゥルメンタルもタイプで埋め、-5から+5秒の専用オフセット付き。',
    'feature.library.title':'散らからないライブラリ','feature.library.body':'プレイリスト、お気に入り、ダウンロード、Canvas付きSpotifyインポート、ストリーク、Replay Stories、パーティールームに同期するカスタムプロフィール。',
    'feature.audio.title':'イコライザーと正直な音声情報','feature.audio.body':'イコライザー、3・5・8・12秒のMixクロスフェード／オーバーラップ、波型シーク、ガラスの音量、正直な形式情報。','feature.widget.title':'ホーム画面のウィジェット','feature.widget.body':'四角、ワイド、大、ピルの元のウィジェット。設定画面、バイナル、ガラスの帯付き。',
    'feature.glass.title':'Glass Stage、横に開く','feature.glass.body':'横向きでランドスケープステージに。アートワーク、歌詞、キュー、時計、日付、バッテリー、アートワークを隠さないキャプション。',
    'feature.together.title':'Listen Together','feature.together.body':'公式サーバーで1ルーム最大30人。同期キュー、GIFとモーションフォトのチャット、vote skip、ホストと共同ホスト、プロフィール同期。',
    'feature.guess.title':'曲当てゲーム','feature.guess.body':'ソロABCDE、またはプールレース対決。1から5曲を出し、ヒントは1ゲーム5回。タイトル入力なしで全言語に公平。',
    'showcase.eyebrow':'ショーケース','showcase.1.title1':'プレイヤーが、','showcase.1.title2':'咲く。','showcase.1.body':'アートワーク、同期歌詞、翻訳、再生操作がひとつの静かな画面に。','showcase.1.tab':'プレイヤー',
    'showcase.2.title1':'あなたについてくる','showcase.2.title2':'歌詞。','showcase.2.body':'フローティング歌詞は他のアプリの上でも読みやすく、小さなバブルに戻ります。','showcase.2.tab':'フローティング',
    'showcase.3.title1':'ピル、カード、','showcase.3.title2':'ロック画面。','showcase.3.body':'Dynamic Islandとアンビエント歌詞が、スマホを奪わずに曲を近くに保ちます。','showcase.3.tab':'Island',
    'showcase.4.title1':'その一行を','showcase.4.title2':'あなたのものに。','showcase.4.body':'残しておきたい瞬間から、曲ポスターと歌詞動画を作れます。','showcase.4.tab':'スタジオ',
    'gallery.eyebrow':'クリエイティブギャラリー','gallery.title1':'曲が','gallery.title2':'思い出になる。','gallery.body':'心に残る一行から作るポスター、モーションフォト、GIF、歌詞動画。27言語のCode、インストゥルメンタルのタイプ、専用歌詞オフセットも。','gallery.poster':'曲ポスター','gallery.motion':'モーションフォト','gallery.video':'歌詞動画','gallery.photo':'写真ポスター',
    'open.eyebrow':'オープンソース','open.title1':'開かれたコード。','open.title2':'正直なクレジット。','open.body':'LilyBloom MusicはGPL-3.0で公開開発されています。機能は有料の壁の向こうに隠されず、APKはすべて公式GitHub Releaseから配布されます。','open.item1':'公開ソースコードとリリース履歴','open.item2':'機能制限や有料アンロックなし','open.item3':'GitHubからAPKを直接ダウンロード','open.item4':'BitChordとMornyeをアップストリームとして明記','open.source':'ソースを見る','open.license':'ライセンスを読む',
    'install.1title':'APKをダウンロード','install.1body':'古いスマホでなければ64-bitを選びます。','install.2title':'インストールを許可','install.2body':'Androidに求められたら、ブラウザからのインストールを許可します。','install.3title':'LilyBloomを開く','install.3body':'必要ならサインインするか、すぐに聴き始められます。',
    'faq.title1':'質問に、','faq.title2':'率直に答えます。','faq.body':'まだ困っている場合は、スマホの機種とAndroidバージョンを添えてGitHubでIssueを開いてください。',
    'faq.1q':'どのAPKをダウンロードすべきですか？','faq.1a':'現在のAndroidスマホのほぼすべてでは64-bitを選んでください。32-bitは古いスマホ向けです。x86_64は特定のデバイスやエミュレーター向け、Universalは大きなフォールバックです。',
    'faq.2q':'必要なAndroidバージョンは？','faq.2a':'インストール前に、最新のGitHub Releaseノートで現在の最低Androidバージョンを確認してください。',
    'faq.3q':'なぜPlay Storeにないのですか？','faq.3a':'LilyBloomはGitHub Releasesから直接配布され、ビルドを公開・確認可能にし、ストアの制限なしで利用できるようにしています。',
    'faq.4q':'本当にオープンソースですか？','faq.4a':'はい。LilyBloom MusicはGPL-3.0で、BitChordとMornyeをアップストリームとして明記しています。',
    'faq.5q':'アップデートはどうなりますか？','faq.5a':'新しい公開ビルドはGitHub Releasesに掲載されます。同じアーキテクチャのビルドをダウンロードし、前のバージョンの上にインストールしてください。',
    'faq.6q':'なぜフローティング歌詞とDynamic Islandにオーバーレイ権限が必要ですか？','faq.6a':'Androidでは、他のアプリの上に歌詞やIslandを描画する前に「他のアプリの上に表示」権限が必要です。機能と権限はいつでもオフにできます。',
    'faq.7q':'支払いでロックされる機能はありますか？','faq.7a':'ありません。LilyBloomに機能制限はありません。公開ビルドがフルビルドです。',
    'contact.eyebrow':'連絡先＆クレジット','contact.title1':'人が作り、','contact.title2':'丁寧にテスト。','contact.developer':'開発者','contact.bio':'Android開発者、セキュリティ研究者。オープンソースメンテナー。','contact.issues':'バグ報告・機能リクエスト',
    'support.eyebrow':'サポート','support.title':'LilyBloomを咲かせ続ける。','support.body':'LilyBloomは無料でオープンソース、機能制限はありません。あなたの曲のそばにいるアプリなら、コーヒー一杯で開発を応援できます。すべての支援が修正と新機能の時間になります。','support.kofi':'海外からのサポート','support.trakteer':'インドネシア、QRISと電子マネー','support.sponsors':'月額または単発、世界中から','thanks.eyebrow':'特別な感謝','thanks.title':'テスターへ。','thanks.body':'実機でLilyBloomをテストし、問題を丁寧に報告し、アプリを形作るアイデアを届けてくださりありがとうございます。',
    'upstream.eyebrow':'アップストリームクレジット','upstream.body':'LilyBloom MusicはBitChordとMornyeの流れを受け継ぐオープンソースフォークで、GPL-3.0のもと、アップストリームのクレジットを明記して配布されます。',
    'closing.body':'公開ビルドをダウンロードし、歌詞を追い、次の曲をあなたのものに。','footer.line':'オープンソースAndroid音楽プレイヤー · GPL-3.0',
    'feature.liquid.title':'リキッドグラスとオーロラ','feature.liquid.body':'ボトムバー、ダイアログ、メニュー、スライダーのPrismalリキッドグラス。面ごとのぼかし軽減、漂いを止められる穏やかなオーロラ。','faq.8q':'Listen Togetherは何人まで？','faq.8a':'公式サーバーで1ルーム最大30人。パーティー数に制限はなく、ルームは最大12時間。アプリを離れても退出させられません。','faq.9q':'歌詞オフセットのプラスとマイナスは？','faq.9a':'プレイヤーも歌詞動画もLRC方式です。プラスで歌詞が早く、マイナスで遅くなります。歌詞動画は-5から+5秒、0.1秒刻みで、プレイヤーとは別です。','faq.10q':'対応言語はいくつ？','faq.10a':'合計22言語。アプリ内のヘルプとFAQは丁寧な文体です。歌詞は元のタイムスタンプを保ち、翻訳とローマ字は原文に付きます。','mock.track':'真夜中の庭','mock.artist':'LilyBloomセッション','mock.lyric1':'静かな花が育つ場所にいて','mock.lyric2':'あなたの音が帰ってくる','mock.lyric3':'夜のすべての色の中で','mock.lyric4':'すべての花びらがあなたの名前を知っている','mock.homeSub':'こんばんは','mock.search':'曲、アーティスト、アルバムを検索','mock.continue':'続きを聴く','mock.island':'再生中','mock.translate':'翻訳','mock.romanize':'ローマ字','mock.photo':'写真','mock.song':'曲','mock.card':'カード','mock.effect':'効果','mock.library':'ライブラリ','mock.version':'バージョン','mock.license':'ライセンス','mock.upstream':'アップストリーム','mock.build':'ビルド','mock.source':'配布元','mock.open':'開く'
  }
};

const englishCopy = {};
document.querySelectorAll('[data-i18n]').forEach((el) => {
  if (!(el.dataset.i18n in englishCopy)) englishCopy[el.dataset.i18n] = el.textContent.trim();
});

let releaseData = null;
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

const SOUND_LABELS = {
  en: ['Sound off', 'Sound on'], ar: ['الصوت متوقف', 'الصوت يعمل'], de: ['Ton aus', 'Ton an'],
  es: ['Sonido desactivado', 'Sonido activado'], fr: ['Son coupé', 'Son activé'], hi: ['ध्वनि बंद', 'ध्वनि चालू'],
  id: ['Suara nonaktif', 'Suara aktif'], it: ['Audio disattivato', 'Audio attivato'], ja: ['サウンドオフ', 'サウンドオン'],
  ko: ['소리 꺼짐', '소리 켜짐'], nl: ['Geluid uit', 'Geluid aan'], pl: ['Dźwięk wyłączony', 'Dźwięk włączony'],
  pt: ['Som desligado', 'Som ligado'], ru: ['Звук выключен', 'Звук включён'], sv: ['Ljud av', 'Ljud på'],
  th: ['ปิดเสียง', 'เปิดเสียง'], tr: ['Ses kapalı', 'Ses açık'], vi: ['Tắt tiếng', 'Bật tiếng'],
  zh: ['静音', '声音开启'], 'zh-Hant': ['靜音', '聲音開啟'], 'zh-HK': ['靜音', '聲音開啟'], 'zh-TW': ['靜音', '聲音開啟']
};
let activeLocale = null;
let languageRequest = 0;

async function applyLanguage(mode, save = true) {
  const request = ++languageRequest;
  const language = resolveLanguage(mode);
  if (language === 'ja') loadJapaneseFonts();
  const locale = await loadLocale(language);
  if (request !== languageRequest) return;
  activeLocale = locale;
  root.dataset.languageMode = mode;
  applyDocumentLanguage(root, language);
  document.querySelectorAll('[data-language-select]').forEach((select) => { select.value = mode; });
  const dictionary = translations[language] || locale?.landing || {};
  document.querySelectorAll('[data-i18n]').forEach((el) => {
    const key = el.dataset.i18n;
    el.textContent = language === 'en' ? (englishCopy[key] || el.textContent) : (dictionary[key] || englishCopy[key] || el.textContent);
  });
  document.querySelectorAll('[data-localized-screen]').forEach((img) => { img.src = `/showcase/${img.dataset.localizedScreen}-${screenshotLanguage(language)}-${img.dataset.themeVariant}.webp`; });
  document.title = 'LilyBloom Music · Your sound in bloom';
  if (save) { try { localStorage.setItem('lilybloom-language', mode); } catch {} }
  renderReleaseMeta();
  document.querySelectorAll('.gallery-video').forEach((video) => syncSoundButton(video));
  requestAnimationFrame(() => ScrollTrigger.refresh());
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

populateLanguageSelects();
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

/* Header + mobile menu + bottom pill */
const header = document.querySelector('[data-header]');
const menuButton = document.querySelector('[data-menu-button]');
const mobileMenu = document.querySelector('[data-mobile-menu]');
const mobilePill = document.querySelector('[data-mobile-pill]');
const hero = document.querySelector('.hero');
const downloadSection = document.querySelector('#download');
const footer = document.querySelector('.site-footer');
let pillAllowed = false;

function updateChrome() {
  header.classList.toggle('is-scrolled', scrollY > 24);
  const heroBottom = hero.getBoundingClientRect().bottom;
  const downloadRect = downloadSection.getBoundingClientRect();
  const footerRect = footer.getBoundingClientRect();
  const blocked = downloadRect.top < innerHeight * .9 || footerRect.top < innerHeight;
  pillAllowed = innerWidth <= 680 && heroBottom <= 0 && !blocked;
  mobilePill.classList.toggle('is-visible', pillAllowed);
  mobilePill.setAttribute('aria-hidden', String(!pillAllowed));
  mobilePill.inert = !pillAllowed;
}
addEventListener('scroll', updateChrome, { passive: true });
addEventListener('resize', updateChrome);
updateChrome();

function closeMenu() {
  menuButton.setAttribute('aria-expanded', 'false');
  mobileMenu.hidden = true;
}
menuButton.addEventListener('click', () => {
  const open = menuButton.getAttribute('aria-expanded') !== 'true';
  menuButton.setAttribute('aria-expanded', String(open));
  mobileMenu.hidden = !open;
  if (open && !reduceMotion.matches) animate(mobileMenu, { opacity: [0,1], y: [-10,0] }, { duration: .32, ease: [.22,1,.36,1] });
});
mobileMenu.querySelectorAll('a').forEach((link) => link.addEventListener('click', closeMenu));
document.addEventListener('pointerdown', (event) => {
  if (mobileMenu.hidden) return;
  if (!mobileMenu.contains(event.target) && !menuButton.contains(event.target)) closeMenu();
});
document.addEventListener('keydown', (event) => {
  if (event.key === 'Escape' && !mobileMenu.hidden) {
    closeMenu();
    menuButton.focus();
  }
});

/* FAQ + other builds: Motion micro-interactions */
document.querySelectorAll('.faq-item').forEach((item) => {
  const button = item.querySelector('button');
  const answer = item.querySelector('.faq-answer');
  button.addEventListener('click', () => {
    const willOpen = button.getAttribute('aria-expanded') !== 'true';
    document.querySelectorAll('.faq-item').forEach((other) => {
      const otherButton = other.querySelector('button');
      const otherAnswer = other.querySelector('.faq-answer');
      other.classList.remove('is-open');
      otherButton.setAttribute('aria-expanded', 'false');
      if (other !== item) otherAnswer.hidden = true;
    });
    item.classList.toggle('is-open', willOpen);
    button.setAttribute('aria-expanded', String(willOpen));
    answer.hidden = !willOpen;
    if (willOpen && !reduceMotion.matches) {
      animate(answer, { opacity: [0,1], y: [-8,0] }, { duration: .38, ease: [.22,1,.36,1] });
    }
    setTimeout(() => ScrollTrigger.refresh(), 420);
  });
});

const otherToggle = document.querySelector('[data-other-toggle]');
const otherPanel = document.querySelector('[data-other-panel]');
otherToggle.addEventListener('click', () => {
  const open = otherToggle.getAttribute('aria-expanded') !== 'true';
  otherToggle.setAttribute('aria-expanded', String(open));
  otherToggle.lastElementChild.textContent = open ? '−' : '＋';
  otherPanel.hidden = !open;
  if (open && !reduceMotion.matches) animate(otherPanel, { opacity: [0,1], y: [-8,0] }, { duration: .36, ease: [.22,1,.36,1] });
  setTimeout(() => ScrollTrigger.refresh(), 400);
});

/* Showcase state */
const sceneGlows = [
  'rgba(214,119,62,.34)',
  'rgba(151,166,96,.32)',
  'rgba(125,139,79,.36)',
  'rgba(184,92,54,.34)'
];
let activeScene = 0;
let showcaseTrigger = null;
function setScene(index) {
  activeScene = Math.max(0, Math.min(3, index));
  document.querySelectorAll('[data-scene-panel]').forEach((panel) => panel.classList.toggle('is-active', Number(panel.dataset.scenePanel) === activeScene));
  document.querySelectorAll('[data-scene-screen]').forEach((screen) => screen.classList.toggle('is-active', Number(screen.dataset.sceneScreen) === activeScene));
  document.querySelectorAll('[data-scene-button]').forEach((button) => {
    const active = Number(button.dataset.sceneButton) === activeScene;
    button.classList.toggle('is-active', active);
    button.setAttribute('aria-selected', String(active));
  });
  document.querySelector('[data-showcase-glow]')?.style.setProperty('--glow', sceneGlows[activeScene]);
}
setScene(0);
document.querySelectorAll('[data-scene-button]').forEach((button) => {
  button.addEventListener('click', () => {
    const index = Number(button.dataset.sceneButton);
    if (showcaseTrigger && innerWidth >= 1101 && !reduceMotion.matches) {
      const y = showcaseTrigger.start + (showcaseTrigger.end - showcaseTrigger.start) * (index / 3);
      window.__lenis?.scrollTo(y, { duration: 1.1 }) || scrollTo({ top: y, behavior: 'smooth' });
    } else {
      setScene(index);
    }
  });
});
let touchStartX = null;
const showcaseStage = document.querySelector('[data-showcase-stage]');
showcaseStage.addEventListener('touchstart', (event) => { touchStartX = event.changedTouches[0].clientX; }, { passive: true });
showcaseStage.addEventListener('touchend', (event) => {
  if (touchStartX === null) return;
  const delta = event.changedTouches[0].clientX - touchStartX;
  if (Math.abs(delta) > 48) setScene(activeScene + (delta < 0 ? 1 : -1));
  touchStartX = null;
}, { passive: true });

/* Motion hover/press */
if (!reduceMotion.matches) {
  document.querySelectorAll('.button, .scene-controls button, .faq-item > button').forEach((el) => {
    press(el, () => {
      animate(el, { scale: .975 }, { duration: .14, ease: 'easeOut' });
      return () => animate(el, { scale: 1 }, { duration: .24, ease: [.22,1,.36,1] });
    });
  });
  if (finePointer.matches) {
    document.querySelectorAll('[data-hover-card]').forEach((card) => {
      hover(card, () => {
        animate(card, { y: -5 }, { duration: .38, ease: [.22,1,.36,1] });
        return () => animate(card, { y: 0 }, { duration: .42, ease: [.22,1,.36,1] });
      });
    });
    document.querySelectorAll('[data-float-card]').forEach((card, index) => {
      animate(card, { y: [0, index ? 9 : -9, 0] }, { duration: 5.5 + index, repeat: Infinity, ease: 'easeInOut' });
    });
  }
}

/* GSAP + Lenis */
gsap.registerPlugin(ScrollTrigger);
let lenis = null;
if (!reduceMotion.matches && finePointer.matches) {
  lenis = new Lenis({ lerp: .085, smoothWheel: true, wheelMultiplier: .92, anchors: true });
  window.__lenis = lenis;
  lenis.on('scroll', () => { ScrollTrigger.update(); updateChrome(); });
  gsap.ticker.add((time) => lenis.raf(time * 1000));
  gsap.ticker.lagSmoothing(0);
}

if (!reduceMotion.matches) {
  gsap.fromTo('.hero-title .word', { yPercent: 112, autoAlpha: 0, filter: 'blur(8px)' }, {
    yPercent: 0, autoAlpha: 1, filter: 'blur(0px)', duration: 1.05, ease: 'power4.out', stagger: .075, delay: .08
  });
  gsap.fromTo('.hero-period', { autoAlpha: 0, y: 18 }, { autoAlpha: 1, y: 0, duration: .7, ease: 'power3.out', delay: .52 });

  gsap.utils.toArray('[data-reveal]').forEach((el) => {
    if (el.closest('.hero')) {
      gsap.fromTo(el, { y: 26, autoAlpha: 0 }, { y: 0, autoAlpha: 1, duration: .9, ease: 'power3.out', delay: .18 });
      return;
    }
    gsap.fromTo(el, { y: 38, autoAlpha: 0 }, {
      y: 0, autoAlpha: 1, duration: .95, ease: 'power3.out',
      scrollTrigger: { trigger: el, start: 'top 86%', once: true }
    });
  });
  gsap.utils.toArray('[data-reveal-group]').forEach((group) => {
    gsap.fromTo(group.querySelectorAll('[data-reveal-item]'), { y: 42, autoAlpha: 0 }, {
      y: 0, autoAlpha: 1, duration: .9, ease: 'power3.out', stagger: .075,
      scrollTrigger: { trigger: group, start: 'top 84%', once: true }
    });
  });
  gsap.to('.phone-hero', {
    y: 18, ease: 'none',
    scrollTrigger: { trigger: '.hero-stage', start: 'top bottom', end: 'bottom top', scrub: 1 }
  });
  gsap.to('.hero-glow', {
    yPercent: 14, scale: 1.08, ease: 'none',
    scrollTrigger: { trigger: '.hero', start: 'top top', end: 'bottom top', scrub: 1.1 }
  });

  const mm = gsap.matchMedia();
  mm.add('(min-width: 1101px) and (hover: hover) and (pointer: fine) and (orientation: landscape)', () => {
    showcaseTrigger = ScrollTrigger.create({
      trigger: '[data-showcase-section]',
      start: 'top top',
      end: '+=1900',
      pin: true,
      anticipatePin: 1,
      scrub: .65,
      onUpdate: (self) => {
        const index = Math.min(3, Math.floor(self.progress * 4));
        if (index !== activeScene) setScene(index);
      }
    });
    return () => { showcaseTrigger?.kill(); showcaseTrigger = null; };
  });
}
addEventListener('load', () => ScrollTrigger.refresh());

/* GitHub Release downloads */
function formatBytes(bytes, language) {
  if (!bytes) return 'APK';
  const units = ['B','KB','MB','GB'];
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) { value /= 1024; unit++; }
  return `${new Intl.NumberFormat(language, { maximumFractionDigits: value >= 10 ? 0 : 1 }).format(value)} ${units[unit]}`;
}
function classifyAsset(asset) {
  const name = asset.name.toLowerCase();
  if (!name.endsWith('.apk')) return null;
  if (name.includes('arm64') || name.includes('aarch64') || name.includes('64-bit') || name.includes('64bit')) return 'arm64';
  if (name.includes('armeabi') || name.includes('arm-v7') || name.includes('armv7') || name.includes('32-bit') || name.includes('32bit')) return 'arm32';
  if (name.includes('x86_64') || name.includes('x86-64')) return 'x86';
  if (name.includes('universal')) return 'universal';
  // LilyBloom's unsuffixed public APK is the primary 64-bit build.
  if (/^lilybloom-music-v[\d.]+\.apk$/.test(name)) return 'arm64';
  return null;
}
function renderReleaseMeta() {
  const language = root.dataset.language || 'en';
  const latestLabel = language === 'id' ? 'Rilis terbaru' : language === 'ja' ? '最新リリース' : (activeLocale?.latest || 'Latest release');
  document.querySelectorAll('[data-release-version]').forEach((el) => {
    el.textContent = releaseData?.tag_name || latestLabel;
  });
  document.querySelectorAll('[data-release-date]').forEach((el) => {
    if (!releaseData?.published_at) { el.textContent = ''; return; }
    const date = new Intl.DateTimeFormat(language, { year: 'numeric', month: 'short', day: 'numeric' }).format(new Date(releaseData.published_at));
    el.textContent = `· ${date}`;
  });
  document.querySelectorAll('[data-total-downloads]').forEach((el) => {
    el.textContent = typeof releaseData?.totalDownloads === 'number'
      ? new Intl.NumberFormat(language).format(releaseData.totalDownloads)
      : '·';
  });
  document.querySelectorAll('[data-release-status]').forEach((el) => {
    if (!releaseData?.tag_name) { el.textContent = latestLabel; return; }
    const date = releaseData.published_at
      ? new Intl.DateTimeFormat(language, { year: 'numeric', month: 'long', day: 'numeric' }).format(new Date(releaseData.published_at))
      : '';
    const released = language === 'id' ? 'dirilis' : language === 'ja' ? 'リリース' : (activeLocale?.released || 'released');
    el.textContent = date ? `${releaseData.tag_name}, ${released} ${date}` : releaseData.tag_name;
  });
  if (releaseData?.assetsByKind) {
    Object.entries(releaseData.assetsByKind).forEach(([kind, asset]) => {
      document.querySelectorAll(`[data-size="${kind}"]`).forEach((el) => { el.textContent = formatBytes(asset.size, language); });
    });
  }
}
async function loadRelease() {
  try {
    const response = await fetch('https://api.github.com/repos/21xthSerenade/LilyBloom-Music/releases/latest', {
      headers: { Accept: 'application/vnd.github+json' }
    });
    if (!response.ok) throw new Error(`GitHub ${response.status}`);
    const data = await response.json();
    const assetsByKind = {};
    for (const asset of data.assets || []) {
      const kind = classifyAsset(asset);
      if (kind && !assetsByKind[kind]) assetsByKind[kind] = asset;
    }
    let totalDownloads = null;
    try {
      let total = 0; let page = 1; let seen = false;
      while (page <= 10) {
        const listResponse = await fetch(`https://api.github.com/repos/21xthSerenade/LilyBloom-Music/releases?per_page=100&page=${page}`, {
          headers: { Accept: 'application/vnd.github+json' }
        });
        if (!listResponse.ok) break;
        const releases = await listResponse.json();
        if (!Array.isArray(releases) || releases.length === 0) break;
        seen = true;
        for (const release of releases) for (const asset of release.assets || []) total += asset.download_count || 0;
        if (releases.length < 100) break;
        page++;
      }
      if (seen) totalDownloads = total;
    } catch {}
    releaseData = { ...data, assetsByKind, totalDownloads };
    Object.entries(assetsByKind).forEach(([kind, asset]) => {
      document.querySelectorAll(`[data-download="${kind}"]`).forEach((link) => { link.href = asset.browser_download_url; });
    });
  } catch {
    document.querySelectorAll('[data-download]').forEach((link) => { link.href = releaseFallback; });
  } finally {
    renderReleaseMeta();
  }
}
loadRelease();

/* Gallery media: muted loop while visible, one unmuted at a time. */
const galleryVideos = [...document.querySelectorAll('video.gallery-video')];
function syncSoundButton(video) {
  const button = video.parentElement?.querySelector('[data-sound-toggle]');
  if (!button) return;
  const labels = SOUND_LABELS[root.dataset.language] || SOUND_LABELS.en;
  button.textContent = video.muted ? labels[0] : labels[1];
  button.setAttribute('aria-label', video.muted ? labels[1] : labels[0]);
}
document.querySelectorAll('[data-sound-toggle]').forEach((button) => {
  button.addEventListener('click', () => {
    const video = button.parentElement.querySelector('video');
    if (!video) return;
    const unmuting = video.muted;
    if (unmuting) galleryVideos.forEach((other) => { if (other !== video) { other.muted = true; syncSoundButton(other); } });
    video.muted = !unmuting;
    syncSoundButton(video);
    if (unmuting) video.play().catch(() => {});
  });
});
if (galleryVideos.length && !reduceMotion.matches && 'IntersectionObserver' in window) {
  const galleryObserver = new IntersectionObserver((entries) => {
    entries.forEach((entry) => {
      const video = entry.target;
      if (entry.isIntersecting) video.play().catch(() => {});
      else video.pause();
    });
  }, { threshold: .35 });
  galleryVideos.forEach((video) => galleryObserver.observe(video));
}
