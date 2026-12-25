package com.lilybloom.music.data.settings

import com.lilybloom.music.data.model.HomeLayout
import com.lilybloom.music.data.webdav.update
import com.lilybloom.music.ui.components.VideoThumbnails
import com.lilybloom.music.ui.haptics.HapticsSettings
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.media3.common.Player
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.auth.AuthStore
import com.lilybloom.music.data.Http
import com.lilybloom.music.data.scrobbling.ScrobbleRetry
import com.lilybloom.music.data.canvas.SpotifyToken
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.proxy.ProxyConfig
import com.lilybloom.music.data.proxy.ProxyProtocol
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.proxy.ProxyRouter
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.playback.AutoMixVisualFeed
import com.lilybloom.music.playback.EqLayout
import com.lilybloom.music.playback.EqualizerPreset
import com.lilybloom.music.ui.player.AutoMixArtworkPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

internal const val KEY_QUALITY_LEGACY = "audio_quality"

internal const val KEY_QUALITY_WIFI = "audio_quality_wifi"

internal const val KEY_QUALITY_CELLULAR = "audio_quality_cellular"

internal const val KEY_UPGRADE_LENGTH_SLACK_SECONDS = "upgrade_length_slack_seconds"

internal const val KEY_QUALITY_DOWNLOAD = "audio_quality_download"

internal const val KEY_WIFI_ONLY_DOWNLOADS = "wifi_only_downloads"

internal const val KEY_EXPORT_DOWNLOADS = "export_downloads"

internal const val KEY_SYNC_DOWNLOADED_PLAYLISTS = "sync_downloaded_playlists"

internal const val KEY_DOWNLOAD_LIKED_SONGS = "download_liked_songs"

internal const val KEY_CROSSFADE = "crossfade_seconds"

internal const val KEY_SMART_FADE = "smart_fade_enabled"

internal const val KEY_HAPTIC_FEEDBACK = "haptic_feedback_enabled"

internal const val KEY_AUTOMIX_ART_TRANSITION = "automix_art_transition"

internal const val KEY_AUTOMIX_MINI_ART_TRANSITION = "automix_mini_art_transition"

internal const val KEY_SLEEP_TIMER_FADE_OUT = "sleep_timer_fade_out"

internal const val KEY_AUTOMIX_PERFORMANCE_MODE = "automix_performance_mode"

internal const val KEY_SKIP_SILENCE = "skip_silence"

internal const val KEY_OUTPUT_PCM_MODE = "output_pcm_mode"

internal const val KEY_PREFER_USB_DAC = "prefer_usb_dac"

internal const val KEY_BIT_PERFECT_MODE = "bit_perfect_mode"

internal const val KEY_USB_ALLOW_FIXED_VOLUME = "usb_allow_fixed_volume"

internal const val KEY_CONVERT_FOR_LIMITED_DAC = "convert_for_limited_dac"

internal const val KEY_LOUDNESS_NORMALIZATION = "loudness_normalization"

internal const val KEY_LOUDNESS_OFF_ON_SPEAKER = "loudness_off_on_speaker"

internal const val KEY_DOLBY_ATMOS = "dolby_atmos"

internal const val KEY_DIRECT_SOURCE_STREAM = "direct_source_stream"

internal const val KEY_YOUTUBE_PREMIUM_AUDIO = "youtube_premium_audio"

internal const val KEY_SPATIAL_AUDIO = "spatial_audio"

internal const val KEY_EQ_ENABLED = "equalizer_enabled"

internal const val KEY_EQ_MODE = "equalizer_mode"

internal const val KEY_EQ_TONE_X = "equalizer_tone_x"

internal const val KEY_EQ_TONE_Y = "equalizer_tone_y"

internal const val KEY_EQ_FOCUSED = "equalizer_focused"

internal const val KEY_EQ_BALANCE = "equalizer_balance"

internal const val KEY_EQ_TEMPO_PERCENT = "equalizer_tempo_percent"

internal const val KEY_EQ_PITCH_PERCENT = "equalizer_pitch_percent"

internal const val KEY_EQ_SAMPLE_RATE_PERCENT = "equalizer_sample_rate_percent"

internal const val KEY_EQ_BANDS = "equalizer_bands"

internal const val KEY_SPEED = "playback_speed"

internal const val KEY_KARAOKE_LEVEL = "karaoke_vocal_level"

internal const val KEY_KARAOKE_DRUMS = "karaoke_drums_level"

internal const val KEY_KARAOKE_BASS = "karaoke_bass_level"

internal const val KEY_KARAOKE_OTHER = "karaoke_other_level"

internal const val KEY_THEME = "theme_mode"

internal const val KEY_APP_FONT = "app_font"

internal const val KEY_AUTOPLAY = "autoplay"

internal const val KEY_AUTO_PLAY_ON_BLUETOOTH_CONNECTION = "auto_play_on_bluetooth_connection"

internal const val KEY_SHUFFLE_ENABLED = "shuffle_enabled"

internal const val KEY_REPEAT_MODE = "repeat_mode"

internal const val KEY_NERD_STATS = "show_nerd_stats"

internal const val KEY_BEST_PART = "show_best_part"

internal const val KEY_LISTEN_TOGETHER_BUTTON = "show_listen_together_button"

internal const val KEY_KEEP_SCREEN_ON = "keep_screen_on"

internal const val KEY_CACHE_LIMIT = "audio_cache_limit_bytes"

internal const val KEY_REDUCE_ANIMATION = "reduce_animation"

internal const val KEY_ONBOARDING_COMPLETE = "onboarding_complete"

internal const val KEY_HIGH_PERFORMANCE_MODE = "high_performance_mode"

internal const val KEY_PERFORMANCE_REFRESH_RATE = "performance_refresh_rate"

internal const val KEY_STOP_ON_TASK_REMOVED = "stop_on_task_removed"

internal const val KEY_HIDE_PLAYER_HANDLE = "hide_player_handle"

internal const val KEY_HIDE_STATUS_BAR_IN_PLAYER = "hide_status_bar_in_player"

internal const val KEY_HIDE_SONG_STATUS = "hide_song_status"

internal const val KEY_HIDE_LYRICS_PREVIEW = "hide_lyrics_preview"

internal const val KEY_SHOW_PLAYER_VOLUME = "show_player_volume"

internal const val KEY_LYRICS_CARD_LOGO = "lyrics_card_logo"

internal const val KEY_SHOW_QUEUE_HISTORY = "show_queue_history"

internal const val KEY_SWIPE_TO_PLAY_NEXT = "swipe_to_play_next"

internal const val KEY_DONT_REPEAT_SUGGESTIONS = "dont_repeat_suggestions"

internal const val KEY_PREFER_MUSIC_ONLY = "prefer_music_only"

internal const val KEY_HIDE_RECENTS = "hide_recents"

internal const val KEY_HIDE_HOME_VIDEOS = "hide_home_videos"

internal const val KEY_HIDE_TOP_PICKS = "hide_top_picks"

internal const val KEY_HOME_SPEED_DIAL = "home_speed_dial"

internal const val KEY_KARAOKE_FEATURE = "karaoke_feature"

internal const val KEY_HIDE_HOME_CHIPS = "hide_home_chips"

internal const val KEY_HOME_LAYOUT = "home_layout"

internal const val KEY_HIDE_HOME_MOODS = "hide_home_moods"

internal const val KEY_SQUARE_VIDEO_THUMBNAILS = "square_video_thumbnails"

internal const val KEY_SMART_VERSION_ALIGNMENT = "smart_version_alignment"

internal const val KEY_REDUCE_BLUR = "reduce_dynamic_blur"

internal const val KEY_DISABLE_BLEND_EFFECTS = "disable_blend_effects"

internal const val KEY_LIQUID_GLASS = "liquid_glass"

internal const val KEY_GLASS_PERFORMANCE = "glass_performance"

internal const val KEY_PROGRESSIVE_BLUR = "progressive_blur"

internal const val KEY_LYRICS_BLUR = "lyrics_blur"

internal const val KEY_LYRICS_OFFSET_MS = "lyrics_offset_ms"

internal const val KEY_LYRIC_MOTION_STYLE = "lyric_motion_style"

internal const val KEY_LYRIC_CODE_TILT_PERCENT = "lyric_code_tilt_percent"

internal const val KEY_LYRIC_CODE_DEPTH_PERCENT = "lyric_code_depth_percent"

internal const val KEY_LYRIC_CODE_CAMERA = "lyric_code_camera"

internal const val KEY_TRANSLATION_LANGUAGE = "translation_language"

internal const val KEY_ANIMATED_CANVAS = "animated_canvas"

internal const val KEY_DISABLE_ARTIST_VIDEO = "disable_artist_video"

internal const val KEY_CANVAS_OVER_CELLULAR = "canvas_over_cellular"

internal const val KEY_DISABLE_SPOTIFY_CANVAS = "disable_spotify_canvas"

internal const val KEY_SPOTIFY_CANVAS_AUTO_HIDE = "spotify_canvas_auto_hide"

internal const val KEY_PRIORITIZE_SPOTIFY_CANVAS = "prioritize_spotify_canvas"

internal const val KEY_SIGNATURE_API_ENABLED = "signature_api_enabled"

internal const val KEY_SIGNATURE_API_URL = "signature_api_url"

internal const val KEY_FULL_BLEED_ARTWORK = "full_bleed_artwork"

internal const val KEY_VINYL_ARTWORK = "vinyl_artwork"

internal const val KEY_VINYL_BEAT_PULSE = "vinyl_beat_pulse"

internal const val KEY_VINYL_RING_SHINE = "vinyl_ring_shine"

internal const val KEY_VINYL_ARTWORK_GLOW = "vinyl_artwork_glow"

internal const val KEY_VINYL_RIPPLE_RINGS = "vinyl_ripple_rings"

internal const val KEY_FULL_BLEED_DETAIL_ARTWORK = "full_bleed_detail_artwork"

internal const val KEY_SHOW_TOTAL_DURATION = "show_total_duration"

internal const val KEY_PLAYER_THEME = "player_theme"

internal const val KEY_LEGACY_MESH_GRADIENT = "legacy_mesh_gradient"

internal const val KEY_LAST_PLAYER_SCREEN = "last_player_screen"

internal const val KEY_SYNCED_LYRICS = "synced_lyrics"

internal const val KEY_LYRICS_SOURCES = "lyrics_sources"

internal const val KEY_LYRICS_SOURCES_SEEN = "lyrics_sources_seen"

internal const val KEY_LYRICS_SOURCE_ORDER = "lyrics_source_order"

internal const val KEY_PRIORITIZE_SYLLABLE_SYNC = "prioritize_syllable_sync"

internal const val KEY_REPLAY_GENRES = "replay_genres"

internal const val KEY_FILTER_NON_MUSIC_AUDIO = "filter_non_music_audio"

internal const val KEY_SHOW_CACHE_FOLDER = "show_cache_folder"

internal const val KEY_LOCAL_MUSIC_SORT = "local_music_sort"

internal const val KEY_DOWNLOADED_MUSIC_SORT = "downloaded_music_sort"

internal const val KEY_LIBRARY_SORT = "library_sort"

internal const val KEY_DETAIL_SONG_SORTS = "detail_song_sorts"

internal const val KEY_LOCAL_MUSIC_VIEW_TYPE = "local_music_view_type"

internal const val KEY_DOWNLOADED_MUSIC_VIEW_TYPE = "downloaded_music_view_type"

internal const val KEY_LOCAL_MUSIC_FOLDER_URI = "local_music_folder_uri"

internal const val KEY_WEBDAV_URL = "webdav_url"

internal const val KEY_WEBDAV_USERNAME = "webdav_username"

internal const val KEY_SMB_HOST = "smb_host"

internal const val KEY_SMB_SHARE = "smb_share"

internal const val KEY_SMB_BASE_PATH = "smb_base_path"

internal const val KEY_SMB_USERNAME = "smb_username"

internal const val KEY_PROXY_ENABLED = "proxy_enabled"

internal const val KEY_PROXY_PROTOCOL = "proxy_protocol"

internal const val KEY_PROXY_HOST = "proxy_host"

internal const val KEY_PROXY_PORT = "proxy_port"

internal const val KEY_PROXY_USERNAME = "proxy_username"

internal const val KEY_PROXY_PASSWORD = "proxy_password"

internal const val KEY_PINNED_PLAYLISTS = "pinned_playlists"

internal const val KEY_LASTFM_ENABLED = "lastfm_enabled"

internal const val KEY_LASTFM_USERNAME = "lastfm_username"

internal const val KEY_LASTFM_SESSION_KEY = "lastfm_session_key"

internal const val KEY_LASTFM_API_KEY = "lastfm_api_key"

internal const val KEY_LASTFM_SECRET = "lastfm_secret"

internal const val KEY_LASTFM_ENDPOINT = "lastfm_endpoint"

internal const val KEY_LASTFM_SCROBBLE_ENABLED = "lastfm_scrobble_enabled"

internal const val KEY_LASTFM_NOW_PLAYING = "lastfm_now_playing"

internal const val KEY_LASTFM_PRIMARY_ARTIST_ONLY = "lastfm_primary_artist_only"

internal const val KEY_SCROBBLE_MIN_DURATION = "scrobble_min_duration"

internal const val KEY_SCROBBLE_DELAY_PERCENT = "scrobble_delay_percent"

internal const val KEY_SCROBBLE_DELAY_SECONDS = "scrobble_delay_seconds"

internal const val KEY_LISTENBRAINZ_ENABLED = "listenbrainz_enabled"

internal const val KEY_LISTENBRAINZ_TOKEN = "listenbrainz_token"

internal const val KEY_LISTENBRAINZ_PRIMARY_ARTIST_ONLY = "listenbrainz_primary_artist_only"

internal const val KEY_RESONANCE_ENABLED = "resonance_enabled"

internal const val KEY_RESONANCE_SERVER = "resonance_server"

internal const val KEY_RESONANCE_USERNAME = "resonance_username"

internal const val KEY_RESONANCE_API_KEY = "resonance_api_key"

internal const val KEY_RESONANCE_PRIMARY_ARTIST_ONLY = "resonance_primary_artist_only"

internal const val KEY_RESONANCE_THRESHOLD_PERCENT = "resonance_threshold_percent"

internal const val KEY_SPOTIFY_SPDC_TOKEN = "spotify_spdc_token"

internal const val KEY_DISCORD_USERNAME = "discord_username"

internal const val KEY_DISCORD_NAME = "discord_name"

internal const val KEY_DISCORD_AVATAR = "discord_avatar"

internal const val KEY_DISCORD_RPC_ENABLED = "discord_rpc_enabled"

internal const val KEY_DISCORD_USE_DETAILS = "discord_use_details"

internal const val KEY_DISCORD_SHOW_AUDIO_QUALITY = "discord_show_audio_quality"

internal const val KEY_DISCORD_ADVANCED_MODE = "discord_advanced_mode"

internal const val KEY_DISCORD_STATUS = "discord_status"

internal const val KEY_DISCORD_ACTIVITY_TYPE = "discord_activity_type"

internal const val KEY_DISCORD_ACTIVITY_NAME = "discord_activity_name"

internal const val KEY_DISCORD_BUTTON_1_TEXT = "discord_button_1_text"

internal const val KEY_DISCORD_BUTTON_1_VISIBLE = "discord_button_1_visible"

internal const val KEY_DISCORD_BUTTON_2_TEXT = "discord_button_2_text"

internal const val KEY_DISCORD_BUTTON_2_VISIBLE = "discord_button_2_visible"

internal const val KEY_DISCORD_INFO_DISMISSED = "discord_info_dismissed"

internal const val KEY_LAST_VERSION_CODE = "last_version_code"
