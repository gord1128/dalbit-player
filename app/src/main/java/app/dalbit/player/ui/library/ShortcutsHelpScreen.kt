package app.dalbit.player.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.dalbit.player.R
import app.dalbit.player.ui.components.DalbitIconButton
import app.dalbit.player.ui.components.GroupDivider
import app.dalbit.player.ui.components.GroupRow
import app.dalbit.player.ui.components.GroupedSection

private data class ShortcutEntry(val trigger: String, val action: String)

private val TouchGestures = listOf(
    ShortcutEntry("화면 한 번 탭", "조작 판 표시 / 숨기기"),
    ShortcutEntry("좌·우 두 번 탭", "10초 뒤로 / 앞으로"),
    ShortcutEntry("가로 드래그", "재생 위치 미세 탐색"),
    ShortcutEntry("왼쪽 위·아래 드래그", "화면 밝기 조절"),
    ShortcutEntry("오른쪽 위·아래 드래그", "볼륨 조절"),
    ShortcutEntry("두 손가락 확대·축소", "영상 확대 (최대 4배) 및 이동"),
    ShortcutEntry("화면 길게 누르기", "2배속 재생 (떼면 복귀)"),
    ShortcutEntry("세 손가락 탭", "재생 통계 표시 / 숨기기"),
)

private val KeyboardShortcuts = listOf(
    ShortcutEntry("Space", "재생 / 일시정지"),
    ShortcutEntry("← / →", "5초 뒤로 / 앞으로"),
    ShortcutEntry("J / L", "10초 뒤로 / 앞으로"),
    ShortcutEntry("↑ / ↓", "볼륨 조절"),
    ShortcutEntry("C", "자막 켜기 / 끄기"),
    ShortcutEntry("I", "재생 설정 열기 / 닫기"),
    ShortcutEntry("P", "회차·챕터 목록 열기 / 닫기"),
    ShortcutEntry("F", "전체 화면 전환"),
    ShortcutEntry("Shift + I", "재생 통계 (Ctrl+Alt+Shift+D)"),
    ShortcutEntry("Esc", "열린 패널 닫기"),
)

@Composable
internal fun ShortcutsHelpScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val horizontal = if (maxWidth >= 600.dp) 40.dp else 24.dp
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = horizontal, vertical = 20.dp)
                .widthIn(max = 760.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DalbitIconButton(
                    icon = R.drawable.ic_arrow_back,
                    contentDescription = "설정으로",
                    onClick = onClose,
                )
                Spacer(Modifier.width(4.dp))
                PaneTitle("제스처 및 단축키")
            }

            GroupedSection(title = "터치 제스처") {
                TouchGestures.forEachIndexed { index, item ->
                    if (index > 0) GroupDivider()
                    GroupRow(label = item.trigger, value = item.action)
                }
            }

            GroupedSection(title = "키보드 단축키") {
                KeyboardShortcuts.forEachIndexed { index, item ->
                    if (index > 0) GroupDivider()
                    GroupRow(label = item.trigger, value = item.action)
                }
            }
        }
    }
}
