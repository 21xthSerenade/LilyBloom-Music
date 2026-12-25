package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.icons.SfIcons
import android.content.Intent
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.content.ContentValues
import android.provider.MediaStore
import android.os.Build
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Download
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.Image as ComposeImage
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.lilybloom.music.ui.components.IosSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.iosMenuPanel
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.PartyActivity
import com.lilybloom.music.data.listentogether.PartyChatMessage
import com.lilybloom.music.data.listentogether.PartyMember
import com.lilybloom.music.data.listentogether.ServerConnectionState
import com.lilybloom.music.data.listentogether.ServerUrlError
import com.lilybloom.music.data.model.AVATAR_ART_PX
import com.lilybloom.music.data.model.artworkAt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val PARTY_EMOJIS = listOf(
    "😀", "😁", "😂", "🤣", "😊", "😍", "😘", "😎",
    "🤔", "😴", "😭", "😱", "🥺", "😤", "🙄", "😏",
    "❤️", "🔥", "👏", "👍", "👎", "🙏", "💯", "✨",
    "🎵", "🎶", "🎧", "🎤", "🎸", "🥁", "🎹", "🎺",
    "🌸", "🌙", "⭐", "☀️", "🌧️", "❄️", "🍀", "🦋",
    "🐱", "🐶", "🐰", "🦊", "🐼", "🐸", "🦄", "🐳",
)

private val PARTY_KAOMOJI = listOf(
    "(≧▽≦)", "(◕‿◕)", "(¬‿¬)", "(╯°□°)╯", "¯\\_(ツ)_/¯", "(；￣Д￣)",
    "(´；ω；`)", "(≧ω≦)", "(☆▽☆)", "(￣▽￣)ノ", "(ง •̀_•́)ง", "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧",
)

private val PARTY_EMOJI_CATEGORIES: List<Pair<Int, List<String>>> = listOf(
    R.string.listen_together_emoji_smileys to listOf(
        "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣",
        "😊", "😇", "🙂", "🙃", "😉", "😌", "😍", "🥰",
        "😘", "😗", "😙", "😚", "😋", "😛", "😝", "😜",
        "🤪", "🤨", "🧐", "🤓", "😎", "🥸", "🤩", "🥳",
        "😏", "😒", "😞", "😔", "😟", "😕", "🙁", "☹️",
        "😣", "😖", "😫", "😩", "🥺", "😢", "😭", "😤",
        "😠", "😡", "🤬", "🤯", "😳", "🥵", "🥶", "😱",
        "😨", "😰", "😥", "😓", "🤗", "🤔", "🤭", "🤫",
        "🤥", "😶", "😐", "😑", "😬", "🙄", "😯", "😦",
        "😧", "😮", "😲", "🥱", "😴", "🤤", "😪", "😵",
        "🤐", "🥴", "🤢", "🤮", "🤧", "😷", "🤒", "🤕",
        "🤑", "🤠", "😈", "👿", "👹", "👺", "🤡", "💩",
        "👻", "💀", "☠️", "👽", "👾", "🤖", "🎃", "😺",
        "😸", "😹", "😻", "😼", "😽", "🙀", "😿", "😾",
    ),
    R.string.listen_together_emoji_people to listOf(
        "👋", "🤚", "🖐️", "✋", "🖖", "👌", "🤌", "🤏",
        "✌️", "🤞", "🫰", "🤟", "🤘", "🤙", "👈", "👉",
        "👆", "🖕", "👇", "☝️", "🫵", "👍", "👎", "✊",
        "👊", "🤛", "🤜", "👏", "🙌", "🫶", "👐", "🤲",
        "🤝", "🙏", "✍️", "💅", "🤳", "💪", "🦾", "🦿",
        "🦵", "🦶", "👂", "🦻", "👃", "🧠", "🫀", "🫁",
        "🦷", "🦴", "👀", "👁️", "👅", "👄", "🫦", "👶",
        "🧒", "👦", "👧", "🧑", "👱", "👨", "🧔", "👩",
        "🧓", "👴", "👵", "🙍", "🙎", "🙅", "🙆", "💁",
        "🙋", "🧏", "🙇", "🤦", "🤷", "👮", "🕵️", "💂",
        "🥷", "👷", "🫅", "🤴", "👸", "👳", "👲", "🧕",
        "🤵", "👰", "🤰", "🤱", "👼", "🎅", "🤶", "🦸",
        "🦹", "🧙", "🧚", "🧛", "🧜", "🧝", "🧞", "🧟",
        "🧌", "💆", "💇", "🚶", "🧍", "🧎", "🏃", "💃",
        "🕺", "🕴️", "👯", "🧖", "🧗", "🤺", "🏇", "⛷️",
        "🏂", "🏌️", "🏄", "🚣", "🏊", "⛹️", "🏋️", "🚴",
        "🚵", "🤸", "🤼", "🤽", "🤾", "🤹", "🧘", "🛀",
        "🛌",
    ),
    R.string.listen_together_emoji_animals to listOf(
        "🐶", "🐱", "🐭", "🐹", "🐰", "🦊", "🐻", "🐼",
        "🐻‍❄️", "🐨", "🐯", "🦁", "🐮", "🐷", "🐽", "🐸",
        "🐵", "🙈", "🙉", "🙊", "🐒", "🐔", "🐧", "🐦",
        "🐤", "🐣", "🐥", "🦆", "🦅", "🦉", "🦇", "🐺",
        "🐗", "🐴", "🦄", "🐝", "🪱", "🐛", "🦋", "🐌",
        "🐞", "🐜", "🪰", "🪲", "🪳", "🦟", "🦗", "🕷️",
        "🕸️", "🦂", "🐢", "🐍", "🦎", "🦖", "🦕", "🐙",
        "🦑", "🦐", "🦞", "🦀", "🐡", "🐠", "🐟", "🐬",
        "🐳", "🐋", "🦈", "🦭", "🐊", "🐅", "🐆", "🦓",
        "🦍", "🦧", "🦣", "🐘", "🦛", "🦏", "🐪", "🐫",
        "🦒", "🦘", "🦬", "🐃", "🐂", "🐄", "🐎", "🐖",
        "🐏", "🐑", "🦙", "🐐", "🦌", "🐕", "🐩", "🦮",
        "🐕‍🦺", "🐈", "🐈‍⬛", "🪶", "🐓", "🦃", "🦤", "🦚",
        "🦜", "🦢", "🦩", "🕊️", "🐇", "🦝", "🦨", "🦡",
        "🦫", "🦦", "🦥", "🐁", "🐀", "🐿️", "🦔", "🌵",
        "🎄", "🌲", "🌳", "🌴", "🪵", "🌱", "🌿", "☘️",
        "🍀", "🎍", "🪴", "🎋", "🍃", "🍂", "🍁", "🍄",
        "🐚", "🪨", "🌾", "💐", "🌷", "🌹", "🥀", "🌺",
        "🌸", "🌼", "🌻",
    ),
    R.string.listen_together_emoji_food to listOf(
        "🍏", "🍎", "🍐", "🍊", "🍋", "🍌", "🍉", "🍇",
        "🍓", "🫐", "🍈", "🍒", "🍑", "🥭", "🍍", "🥥",
        "🥝", "🍅", "🍆", "🥑", "🥦", "🥬", "🥒", "🌶️",
        "🫑", "🌽", "🥕", "🫒", "🧄", "🧅", "🥔", "🍠",
        "🫘", "🥐", "🥯", "🍞", "🥖", "🥨", "🧀", "🥚",
        "🍳", "🧈", "🥞", "🧇", "🥓", "🥩", "🍗", "🍖",
        "🦴", "🌭", "🍔", "🍟", "🍕", "🫓", "🥪", "🥙",
        "🧆", "🌮", "🌯", "🫔", "🥗", "🥘", "🫕", "🥫",
        "🍝", "🍜", "🍲", "🍛", "🍣", "🍱", "🥟", "🦪",
        "🍤", "🍙", "🍚", "🍘", "🍥", "🥠", "🥮", "🍢",
        "🍡", "🍧", "🍨", "🍦", "🥧", "🧁", "🍰", "🎂",
        "🍮", "🍭", "🍬", "🍫", "🍿", "🍩", "🍪", "🌰",
        "🥜", "🍯", "🥛", "🍼", "🫖", "☕", "🍵", "🧃",
        "🥤", "🧋", "🍶", "🍺", "🍻", "🥂", "🍷", "🥃",
        "🍸", "🍹", "🧉", "🍾", "🧊", "🥄", "🍴", "🍽️",
        "🥣", "🥡", "🥢", "🧂",
    ),
    R.string.listen_together_emoji_activity to listOf(
        "⚽", "🏀", "🏈", "⚾", "🥎", "🎾", "🏐", "🏉",
        "🥏", "🎱", "🪀", "🏓", "🏸", "🏒", "🏑", "🥍",
        "🏏", "🪃", "🥅", "⛳", "🪁", "🏹", "🎣", "🤿",
        "🥊", "🥋", "🎽", "🛹", "🛼", "🛷", "⛸️", "🥌",
        "🎿", "⛷️", "🏂", "🪂", "🏋️", "🤼", "🤸", "⛹️",
        "🤺", "🤾", "🏌️", "🏇", "🧘", "🏄", "🏊", "🚣",
        "🧗", "🚵", "🚴", "🏆", "🥇", "🥈", "🥉", "🏅",
        "🎖️", "🏵️", "🎗️", "🎫", "🎟️", "🎪", "🤹", "🎭",
        "🩰", "🎨", "🎬", "🎤", "🎧", "🎼", "🎹", "🥁",
        "🪘", "🎷", "🎺", "🪗", "🎸", "🪕", "🎻", "🎲",
        "♟️", "🎯", "🎳", "🎮", "🎰", "🧩",
    ),
    R.string.listen_together_emoji_objects to listOf(
        "⌚", "📱", "📲", "💻", "⌨️", "🖥️", "🖨️", "🖱️",
        "🖲️", "🕹️", "🗜️", "💽", "💾", "💿", "📀", "📼",
        "📷", "📸", "📹", "🎥", "📽️", "🎞️", "📞", "☎️",
        "📟", "📠", "📺", "📻", "🎙️", "🎚️", "🎛️", "🧭",
        "⏱️", "⏲️", "⏰", "🕰️", "⌛", "⏳", "📡", "🔋",
        "🪫", "🔌", "💡", "🔦", "🕯️", "🪔", "🧯", "🛢️",
        "💸", "💵", "💴", "💶", "💷", "🪙", "💰", "💳",
        "💎", "⚖️", "🪜", "🧰", "🔧", "🔨", "⚒️", "🛠️",
        "⛏️", "🪚", "🔩", "⚙️", "🪤", "🧱", "⛓️", "🧲",
        "🔫", "💣", "🧨", "🪓", "🔪", "🗡️", "⚔️", "🛡️",
        "🚬", "⚰️", "🪦", "⚱️", "🏺", "🔮", "📿", "🧿",
        "💈", "⚗️", "🔭", "🔬", "🕳️", "🩹", "🩺", "💊",
        "💉", "🩸", "🧬", "🦠", "🧫", "🧪", "🌡️", "🧹",
        "🪠", "🧺", "🧻", "🚽", "🚰", "🚿", "🛁", "🛀",
        "🧼", "🪥", "🪒", "🧽", "🪣", "🧴", "🛎️", "🔑",
        "🗝️", "🚪", "🪑", "🛋️", "🛏️", "🧸", "🪆", "🖼️",
        "🪞", "🪟", "🛍️", "🛒", "🎁", "🎈", "🎏", "🎀",
        "🪄", "🪅", "🎊", "🎉", "🎎", "🏮", "🎐", "🧧",
        "✉️", "📩", "📨", "📧", "💌", "📥", "📤", "📦",
        "🏷️", "🪧", "📪", "📫", "📬", "📭", "📮", "📯",
        "📜", "📃", "📄", "📑", "🧾", "📊", "📈", "📉",
        "🗒️", "🗓️", "📆", "📅", "🗑️", "📇", "🗃️", "🗳️",
        "🗄️", "📋", "📁", "📂", "🗂️", "🗞️", "📰", "📓",
        "📔", "📒", "📕", "📗", "📘", "📙", "📚", "📖",
        "🔖", "🧷", "🔗", "📎", "🖇️", "📐", "📏", "🧮",
        "📌", "📍", "✂️", "🖊️", "🖋️", "✒️", "🖌️", "🖍️",
        "📝", "✏️", "🔍", "🔎", "🔏", "🔐", "🔒", "🔓",
    ),
    R.string.listen_together_emoji_symbols to listOf(
        "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
        "🤎", "💔", "❣️", "💕", "💞", "💓", "💗", "💖",
        "💘", "💝", "💟", "☮️", "✝️", "☪️", "🕉️", "☸️",
        "✡️", "🔯", "🕎", "☯️", "☦️", "🛐", "⛎", "♈",
        "♉", "♊", "♋", "♌", "♍", "♎", "♏", "♐",
        "♑", "♒", "♓", "🆔", "⚛️", "🉑", "☢️", "☣️",
        "📴", "📳", "🈶", "🈚", "🈸", "🈺", "🈷️", "✴️",
        "🆚", "💮", "🉐", "㊙️", "㊗️", "🈴", "🈵", "🈹",
        "🈲", "🅰️", "🅱️", "🆎", "🆑", "🅾️", "🆘", "❌",
        "⭕", "🛑", "⛔", "📛", "🚫", "💯", "💢", "♨️",
        "🚷", "🚯", "🚳", "🚱", "🔞", "📵", "🚭", "❗",
        "❕", "❓", "❔", "‼️", "⁉️", "🔅", "🔆", "〽️",
        "⚠️", "🚸", "🔱", "⚜️", "🔰", "♻️", "✅", "🈯",
        "💹", "❇️", "✳️", "❎", "🌐", "💠", "Ⓜ️", "🌀",
        "💤", "🏧", "🚾", "♿", "🅿️", "🛗", "🈳", "🈂️",
        "🛂", "🛃", "🛄", "🛅", "🚹", "🚺", "🚼", "⚧️",
        "🚻", "🚮", "🎦", "📶", "🈁", "🔣", "ℹ️", "🔤",
        "🔡", "🔠", "🆖", "🆗", "🆙", "🆒", "🆕", "🆓",
        "0️⃣", "1️⃣", "2️⃣", "3️⃣", "4️⃣", "5️⃣", "6️⃣", "7️⃣",
        "8️⃣", "9️⃣", "🔟", "🔢", "#️⃣", "*️⃣", "⏏️", "▶️",
        "⏸️", "⏯️", "⏹️", "⏺️", "⏭️", "⏮️", "⏩", "⏪",
        "⏫", "⏬", "◀️", "🔼", "🔽", "➡️", "⬅️", "⬆️",
        "⬇️", "↗️", "↘️", "↙️", "↖️", "↕️", "↔️", "↪️",
        "↩️", "⤴️", "⤵️", "🔀", "🔁", "🔂", "🔄", "🔃",
        "🎵", "🎶", "➕", "➖", "➗", "✖️", "♾️", "💲",
        "💱", "™️", "©️", "®️", "👁️‍🗨️", "🔚", "🔙", "🔛",
        "🔝", "🔜", "〰️", "➰", "➿", "✔️", "☑️", "🔘",
        "🔴", "🟠", "🟡", "🟢", "🔵", "🟣", "⚫", "⚪",
        "🟤", "🔺", "🔻", "🔸", "🔹", "🔶", "🔷", "🔳",
        "🔲", "▪️", "▫️", "◾", "◽", "◼️", "◻️", "🟥",
        "🟧", "🟨", "🟩", "🟦", "🟪", "⬛", "⬜", "🟫",
        "🔈", "🔇", "🔉", "🔊", "🔔", "🔕", "📣", "📢",
        "💬", "💭", "🗯️", "♠️", "♣️", "♥️", "♦️", "🃏",
        "🀄", "🕐", "🕑", "🕒", "🕓", "🕔", "🕕", "🕖",
        "🕗", "🕘", "🕙", "🕚", "🕛", "🕜", "🕝", "🕞",
        "🕟", "🕠", "🕡", "🕢", "🕣", "🕤", "🕥",
    ),
    R.string.listen_together_emoji_flags to listOf(
        "🏁", "🚩", "🎌", "🏴", "🏳️", "🏳️‍🌈", "🏳️‍⚧️", "🏴‍☠️",
        "🇦🇨", "🇦🇩", "🇦🇪", "🇦🇫", "🇦🇬", "🇦🇮", "🇦🇱", "🇦🇲",
        "🇦🇴", "🇦🇶", "🇦🇷", "🇦🇸", "🇦🇹", "🇦🇺", "🇦🇼", "🇦🇽",
        "🇦🇿", "🇧🇦", "🇧🇧", "🇧🇩", "🇧🇪", "🇧🇫", "🇧🇬", "🇧🇭",
        "🇧🇮", "🇧🇯", "🇧🇱", "🇧🇲", "🇧🇳", "🇧🇴", "🇧🇶", "🇧🇷",
        "🇧🇸", "🇧🇹", "🇧🇻", "🇧🇼", "🇧🇾", "🇧🇿", "🇨🇦", "🇨🇨",
        "🇨🇩", "🇨🇫", "🇨🇬", "🇨🇭", "🇨🇮", "🇨🇰", "🇨🇱", "🇨🇲",
        "🇨🇳", "🇨🇴", "🇨🇵", "🇨🇷", "🇨🇺", "🇨🇻", "🇨🇼", "🇨🇽",
        "🇨🇾", "🇨🇿", "🇩🇪", "🇩🇬", "🇩🇯", "🇩🇰", "🇩🇲", "🇩🇴",
        "🇩🇿", "🇪🇦", "🇪🇨", "🇪🇪", "🇪🇬", "🇪🇭", "🇪🇷", "🇪🇸",
        "🇪🇹", "🇪🇺", "🇫🇮", "🇫🇯", "🇫🇰", "🇫🇲", "🇫🇴", "🇫🇷",
        "🇬🇦", "🇬🇧", "🇬🇩", "🇬🇪", "🇬🇫", "🇬🇬", "🇬🇭", "🇬🇮",
        "🇬🇱", "🇬🇲", "🇬🇳", "🇬🇵", "🇬🇶", "🇬🇷", "🇬🇸", "🇬🇹",
        "🇬🇺", "🇬🇼", "🇬🇾", "🇭🇰", "🇭🇲", "🇭🇳", "🇭🇷", "🇭🇹",
        "🇭🇺", "🇮🇨", "🇮🇩", "🇮🇪", "🇮🇱", "🇮🇲", "🇮🇳", "🇮🇴",
        "🇮🇶", "🇮🇷", "🇮🇸", "🇮🇹", "🇯🇪", "🇯🇲", "🇯🇴", "🇯🇵",
        "🇰🇪", "🇰🇬", "🇰🇭", "🇰🇮", "🇰🇲", "🇰🇳", "🇰🇵", "🇰🇷",
        "🇰🇼", "🇰🇾", "🇰🇿", "🇱🇦", "🇱🇧", "🇱🇨", "🇱🇮", "🇱🇰",
        "🇱🇷", "🇱🇸", "🇱🇹", "🇱🇺", "🇱🇻", "🇱🇾", "🇲🇦", "🇲🇨",
        "🇲🇩", "🇲🇪", "🇲🇫", "🇲🇬", "🇲🇭", "🇲🇰", "🇲🇱", "🇲🇲",
        "🇲🇳", "🇲🇴", "🇲🇵", "🇲🇶", "🇲🇷", "🇲🇸", "🇲🇹", "🇲🇺",
        "🇲🇻", "🇲🇼", "🇲🇽", "🇲🇾", "🇲🇿", "🇳🇦", "🇳🇨", "🇳🇪",
        "🇳🇫", "🇳🇬", "🇳🇮", "🇳🇱", "🇳🇴", "🇳🇵", "🇳🇷", "🇳🇺",
        "🇳🇿", "🇴🇲", "🇵🇦", "🇵🇪", "🇵🇫", "🇵🇬", "🇵🇭", "🇵🇰",
        "🇵🇱", "🇵🇲", "🇵🇳", "🇵🇷", "🇵🇸", "🇵🇹", "🇵🇼", "🇵🇾",
        "🇶🇦", "🇷🇪", "🇷🇴", "🇷🇸", "🇷🇺", "🇷🇼", "🇸🇦", "🇸🇧",
        "🇸🇨", "🇸🇩", "🇸🇪", "🇸🇬", "🇸🇭", "🇸🇮", "🇸🇯", "🇸🇰",
        "🇸🇱", "🇸🇲", "🇸🇳", "🇸🇴", "🇸🇷", "🇸🇸", "🇸🇹", "🇸🇻",
        "🇸🇽", "🇸🇾", "🇸🇿", "🇹🇦", "🇹🇨", "🇹🇩", "🇹🇫", "🇹🇬",
        "🇹🇭", "🇹🇯", "🇹🇰", "🇹🇱", "🇹🇲", "🇹🇳", "🇹🇴", "🇹🇷",
        "🇹🇹", "🇹🇻", "🇹🇼", "🇹🇿", "🇺🇦", "🇺🇬", "🇺🇲", "🇺🇳",
        "🇺🇸", "🇺🇾", "🇺🇿", "🇻🇦", "🇻🇨", "🇻🇪", "🇻🇬", "🇻🇮",
        "🇻🇳", "🇻🇺", "🇼🇫", "🇼🇸", "🇽🇰", "🇾🇪", "🇾🇹", "🇿🇦",
        "🇿🇲", "🇿🇼", "🏴󠁧󠁢󠁥󠁮󠁧󠁿", "🏴󠁧󠁢󠁳󠁣󠁴󠁿", "🏴󠁧󠁢󠁷󠁬󠁳󠁿",
    ),
)

/** Categorised emoji and kaomoji picker under the room composer. */
@Composable
internal fun PartyEmojiPanel(onEmoji: (String) -> Unit) {
    var tab by remember { mutableStateOf(0) }
    var category by remember { mutableStateOf(0) }
    val tabs = listOf(
        stringResource(R.string.listen_together_emoji),
        stringResource(R.string.listen_together_kaomoji),
    )
    Column(
        Modifier.fillMaxWidth().height(248.dp)
            .padding(horizontal = ROW_INSET, vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            tabs.forEachIndexed { index, label ->
                Box(
                    Modifier.clip(RoundedCornerShape(percent = 50))
                        .background(
                            if (tab == index) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                Color.Transparent
                            },
                        )
                        .clickable { tab = index }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (tab == index) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (tab == 1) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(PARTY_KAOMOJI.chunked(2)) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { kaomoji ->
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .clickable { onEmoji(kaomoji) }
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(kaomoji, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }
        } else {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PARTY_EMOJI_CATEGORIES.forEachIndexed { index, (labelRes, _) ->
                    Box(
                        Modifier.clip(RoundedCornerShape(percent = 50))
                            .background(
                                if (category == index) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    Color.Transparent
                                },
                            )
                            .clickable { category = index }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (category == index) {
                                MaterialTheme.colorScheme.surface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(PARTY_EMOJI_CATEGORIES[category].second.chunked(8)) { row ->
                    Row {
                        row.forEach { emoji ->
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .clickable { onEmoji(emoji) }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    emoji,
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontSize = 26.sp,
                                    ),
                                )
                            }
                        }
                        repeat(8 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
