/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.assistant.detail
 
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import me.rerere.rikkahub.ui.pages.main.WxColors
import me.rerere.rikkahub.ui.pages.main.WxSectionHeader
import me.rerere.rikkahub.ui.pages.main.WxSubTopBar
import me.rerere.rikkahub.ui.pages.main.WxSwitch
import me.rerere.rikkahub.ui.pages.main.WxType
import me.rerere.rikkahub.ui.pages.main.WxValueChevron
import me.rerere.rikkahub.ui.pages.main.wxCard
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.ai.provider.ModelType
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.db.entity.WorkspaceEntity
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.ui.components.ai.ModelSelector
import me.rerere.rikkahub.ui.components.ai.ReasoningButton
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.FormItem
import me.rerere.rikkahub.ui.components.ui.Select
import me.rerere.rikkahub.ui.components.ui.TagsInput
import me.rerere.rikkahub.ui.components.ui.UIAvatar
import me.rerere.rikkahub.ui.hooks.heroAnimation
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.toFixed
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.math.roundToInt
import kotlin.uuid.Uuid
import me.rerere.rikkahub.data.model.Tag as DataTag
 
@Composable
fun AssistantBasicPage(id: String) {
    val vm: AssistantDetailVM = koinViewModel(
        parameters = {
            parametersOf(id)
        }
    )
    val assistant by vm.assistant.collectAsStateWithLifecycle()
    val providers by vm.providers.collectAsStateWithLifecycle()
    val tags by vm.tags.collectAsStateWithLifecycle()
    val workspaces by vm.workspaces.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
 
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = "人设")
        AssistantBasicContent(
            assistant = assistant,
            providers = providers,
            tags = tags,
            workspaces = workspaces,
            onUpdate = { vm.update(it) },
            vm = vm
        )
    }
}

@Composable
internal fun AssistantBasicContent(
    modifier: Modifier = Modifier,
    assistant: Assistant,
    providers: List<me.rerere.ai.provider.ProviderSetting>,
    tags: List<DataTag>,
    workspaces: List<WorkspaceEntity>,
    onUpdate: (Assistant) -> Unit,
    vm: AssistantDetailVM
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 40.dp)
            .imePadding(),
    ) {
        // 演示稿 v13 t-basic：头像名字一张小卡（点头像更换），下面 资料 / 聊天表现 / 模型 / 背景 四组
        var editingName by remember { mutableStateOf<String?>(null) }
        editingName?.let { initial ->
            var value by remember { mutableStateOf(initial) }
            AlertDialog(
                onDismissRequest = { editingName = null },
                title = { Text(stringResource(R.string.assistant_page_name)) },
                text = {
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        onUpdate(assistant.copy(name = value))
                        editingName = null
                    }) { Text(stringResource(R.string.assistant_page_save)) }
                },
                dismissButton = {
                    TextButton(onClick = { editingName = null }) {
                        Text(stringResource(R.string.assistant_page_cancel))
                    }
                },
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .wxCard(WxColors.card, WxColors.cardBorder, corner = 16.dp)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UIAvatar(
                value = assistant.avatar,
                name = assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) },
                onUpdate = { avatar ->
                    onUpdate(
                        assistant.copy(
                            avatar = avatar
                        )
                    )
                },
                modifier = Modifier
                    .size(48.dp)
                    .heroAnimation("assistant_${assistant.id}")
            )
            Spacer(Modifier.width(13.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) },
                    style = WxType.rowTitle.copy(fontSize = 16.sp),
                    color = WxColors.t1,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "点头像更换",
                    style = WxType.greeting,
                    color = WxColors.t2,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }

        WxSectionHeader("资料", inset = 10.dp)
 
        Card(
            colors = CardDefaults.cardColors(containerColor = WxColors.card, contentColor = WxColors.t1),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, WxColors.cardBorder),
        ) {
            // 名称不再整行铺开输入框：点这一行弹小输入框
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable { editingName = assistant.name }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.assistant_page_name),
                    style = WxType.rowTitle,
                    color = WxColors.t1,
                    modifier = Modifier.weight(1f),
                )
                WxValueChevron(assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) })
            }
 
            HorizontalDivider(thickness = 0.5.dp, color = WxColors.divider)
 
            FormItem(
                label = {
                    Text(stringResource(R.string.assistant_page_tags))
                },
                modifier = Modifier.padding(8.dp),
            ) {
                TagsInput(
                    value = assistant.tags,
                    tags = tags,
                    onValueChange = { tagIds, tagList ->
                        vm.updateTags(tagIds, tagList)
                    },
                )
            }
 
            HorizontalDivider(thickness = 0.5.dp, color = WxColors.divider)
 
            FormItem(
                label = {
                    Text(stringResource(R.string.assistant_page_workspace_binding))
                },
                description = {
                    Text(stringResource(R.string.assistant_page_workspace_binding_desc))
                },
                modifier = Modifier.padding(8.dp),
            ) {
                val options = remember(workspaces) { listOf<WorkspaceEntity?>(null) + workspaces }
                Select(
                    options = options,
                    selectedOption = workspaces.find { it.id == assistant.workspaceId?.toString() },
                    onOptionSelected = { selected ->
                        onUpdate(
                            assistant.copy(
                                workspaceId = selected?.id?.let { Uuid.parse(it) }
                            )
                        )
                    },
                    optionToString = { it?.name ?: stringResource(R.string.workspace_no_binding) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
 
        }

        WxSectionHeader("聊天表现", inset = 10.dp)
        Card(
            colors = CardDefaults.cardColors(containerColor = WxColors.card, contentColor = WxColors.t1),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, WxColors.cardBorder),
        ) {
            FormItem(
                modifier = Modifier.padding(8.dp),
                label = {
                    Text(stringResource(R.string.assistant_page_use_assistant_avatar))
                },
                tail = {
                    WxSwitch(
                        checked = assistant.useAssistantAvatar,
                        onCheckedChange = {
                            onUpdate(
                                assistant.copy(
                                    useAssistantAvatar = it
                                )
                            )
                        }
                    )
                }
            )
 
            HorizontalDivider(thickness = 0.5.dp, color = WxColors.divider)
 
            FormItem(
                modifier = Modifier.padding(8.dp),
                label = {
                    Text(stringResource(R.string.assistant_page_split_bubble_by_line_title))
                },
                tail = {
                    WxSwitch(
                        checked = assistant.splitBubbleByLine,
                        onCheckedChange = {
                            onUpdate(
                                assistant.copy(
                                    splitBubbleByLine = it
                                )
                            )
                        }
                    )
                }
            )

            FormItem(
                modifier = Modifier.padding(8.dp),
                label = {
                    Text(stringResource(R.string.assistant_page_split_user_bubble_by_line_title))
                },
                tail = {
                    WxSwitch(
                        checked = assistant.splitUserBubbleByLine,
                        onCheckedChange = {
                            onUpdate(
                                assistant.copy(
                                    splitUserBubbleByLine = it
                                )
                            )
                        }
                    )
                }
            )

            FormItem(
                modifier = Modifier.padding(8.dp),
                label = {
                    Text("允许撤回消息")
                },
                tail = {
                    WxSwitch(
                        checked = assistant.allowRecallBubbles,
                        onCheckedChange = {
                            onUpdate(
                                assistant.copy(
                                    allowRecallBubbles = it
                                )
                            )
                        }
                    )
                }
            )
        }
 
        WxSectionHeader("模型", inset = 10.dp)
        Card(
            colors = CardDefaults.cardColors(containerColor = WxColors.card, contentColor = WxColors.t1),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, WxColors.cardBorder),
        ) {
            FormItem(
                modifier = Modifier.padding(8.dp),
                label = {
                    Text(stringResource(R.string.assistant_page_chat_model))
                },
                description = {
                    Text(stringResource(R.string.assistant_page_chat_model_desc))
                },
                content = {
                    ModelSelector(
                        modelId = assistant.chatModelId,
                        providers = providers,
                        type = ModelType.CHAT,
                        onSelect = {
                            onUpdate(
                                assistant.copy(
                                    chatModelId = it.id
                                )
                            )
                        },
                    )
                }
            )
            HorizontalDivider(thickness = 0.5.dp, color = WxColors.divider)
            FormItem(
                modifier = Modifier.padding(8.dp),
                label = {
                    Text(stringResource(R.string.assistant_page_temperature))
                },
                description = {
                    Text(
                        text = buildAnnotatedString {
                            append(stringResource(R.string.assistant_page_temperature_warning))
                        }
                    )
                },
                tail = {
                    WxSwitch(
                        checked = assistant.temperature != null,
                        onCheckedChange = { enabled ->
                            onUpdate(
                                assistant.copy(
                                    temperature = if (enabled) 1.0f else null
                                )
                            )
                        }
                    )
                }
            ) {
                if (assistant.temperature != null) {
                    var temperatureInput by remember(assistant.id) {
                        mutableStateOf(assistant.temperature.toString())
                    }
                    val temperatureValue = temperatureInput.toFloatOrNull()
                    OutlinedTextField(
                        value = temperatureInput,
                        onValueChange = { value ->
                            temperatureInput = value
                            value.toFloatOrNull()?.takeIf { it in 0f..2f }?.let { temperature ->
                                onUpdate(
                                    assistant.copy(
                                        temperature = temperature
                                    )
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        isError = temperatureValue == null || temperatureValue !in 0f..2f,
                        supportingText = {
                            Text("0 - 2")
                        }
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = WxColors.divider)
            FormItem(
                modifier = Modifier.padding(8.dp),
                label = {
                    Text(stringResource(R.string.assistant_page_top_p))
                },
                description = {
                    Text(
                        text = buildAnnotatedString {
                            append(stringResource(R.string.assistant_page_top_p_warning))
                        }
                    )
                },
                tail = {
                    WxSwitch(
                        checked = assistant.topP != null,
                        onCheckedChange = { enabled ->
                            onUpdate(
                                assistant.copy(
                                    topP = if (enabled) 1.0f else null
                                )
                            )
                        }
                    )
                }
            ) {
                assistant.topP?.let { topP ->
                    var topPInput by remember(assistant.id) {
                        mutableStateOf(topP.toString())
                    }
                    val topPValue = topPInput.toFloatOrNull()
                    OutlinedTextField(
                        value = topPInput,
                        onValueChange = { value ->
                            topPInput = value
                            value.toFloatOrNull()?.takeIf { it in 0f..1f }?.let { nextTopP ->
                                onUpdate(
                                    assistant.copy(
                                        topP = nextTopP
                                    )
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        isError = topPValue == null || topPValue !in 0f..1f,
                        supportingText = {
                            Text("0 - 1")
                        }
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = WxColors.divider)
            FormItem(
                modifier = Modifier.padding(8.dp),
                label = {
                    Text(stringResource(R.string.assistant_page_context_message_size))
                },
                description = {
                    Text(
                        text = stringResource(R.string.assistant_page_context_message_desc),
                    )
                }
            ) {
                Slider(
                    value = assistant.contextMessageSize.toFloat(),
                    onValueChange = {
                        onUpdate(
                            assistant.copy(
                                contextMessageSize = it.roundToInt()
                            )
                        )
                    },
                    valueRange = 0f..512f,
                    steps = 0,
                    modifier = Modifier.fillMaxWidth()
                )
 
                Text(
                    text = if (assistant.contextMessageSize > 0) stringResource(
                        R.string.assistant_page_context_message_count,
                        assistant.contextMessageSize
                    ) else stringResource(R.string.assistant_page_context_message_unlimited),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.75f),
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = WxColors.divider)
            FormItem(
                modifier = Modifier.padding(8.dp),
                label = {
                    Text(stringResource(R.string.assistant_page_reasoning_retention_size))
                },
                description = {
                    Text(
                        text = stringResource(R.string.assistant_page_reasoning_retention_desc),
                    )
                }
            ) {
                // 三档模式: 0=无限制, >0=保留近N轮, 负数=完全不回传
                val retention = assistant.reasoningRetentionRounds
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = retention == 0,
                        onClick = { onUpdate(assistant.copy(reasoningRetentionRounds = 0)) },
                        label = { Text(stringResource(R.string.assistant_page_reasoning_retention_unlimited_short)) }
                    )
                    FilterChip(
                        selected = retention > 0,
                        onClick = { onUpdate(assistant.copy(reasoningRetentionRounds = 50)) },
                        label = { Text(stringResource(R.string.assistant_page_reasoning_retention_keep_rounds)) }
                    )
                    FilterChip(
                        selected = retention < 0,
                        onClick = { onUpdate(assistant.copy(reasoningRetentionRounds = -1)) },
                        label = { Text(stringResource(R.string.assistant_page_reasoning_retention_drop_all)) }
                    )
                }

                if (retention > 0) {
                    Slider(
                        value = retention.toFloat(),
                        onValueChange = {
                            onUpdate(
                                assistant.copy(
                                    reasoningRetentionRounds = it.roundToInt().coerceAtLeast(1)
                                )
                            )
                        },
                        valueRange = 1f..500f,
                        steps = 0,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = stringResource(
                            R.string.assistant_page_reasoning_retention_count,
                            retention
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.75f),
                    )
                } else {
                    Text(
                        text = if (retention == 0) stringResource(R.string.assistant_page_reasoning_retention_unlimited)
                        else stringResource(R.string.assistant_page_reasoning_retention_drop_all_desc),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.75f),
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = WxColors.divider)
            FormItem(
                modifier = Modifier.padding(8.dp),
                label = {
                    Text(stringResource(R.string.assistant_page_stream_output))
                },
                description = {
                    Text(stringResource(R.string.assistant_page_stream_output_desc))
                },
                tail = {
                    WxSwitch(
                        checked = assistant.streamOutput,
                        onCheckedChange = {
                            onUpdate(
                                assistant.copy(
                                    streamOutput = it
                                )
                            )
                        }
                    )
                }
            )
            HorizontalDivider(thickness = 0.5.dp, color = WxColors.divider)
            FormItem(
                modifier = Modifier.padding(8.dp),
                label = {
                    Text(stringResource(R.string.assistant_page_thinking_budget))
                },
            ) {
                ReasoningButton(
                    reasoningLevel = assistant.reasoningLevel,
                    onUpdateReasoningLevel = { level ->
                        onUpdate(assistant.copy(reasoningLevel = level))
                    }
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = WxColors.divider)
            FormItem(
                modifier = Modifier.padding(8.dp),
                label = {
                    Text(stringResource(R.string.assistant_page_max_tokens))
                },
                description = {
                    Text(stringResource(R.string.assistant_page_max_tokens_desc))
                }
            ) {
                OutlinedTextField(
                    value = assistant.maxTokens?.toString() ?: "",
                    onValueChange = { text ->
                        val tokens = if (text.isBlank()) {
                            null
                        } else {
                            text.toIntOrNull()?.takeIf { it > 0 }
                        }
                        onUpdate(
                            assistant.copy(
                                maxTokens = tokens
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(stringResource(R.string.assistant_page_max_tokens_no_limit))
                    },
                    supportingText = {
                        if (assistant.maxTokens != null) {
                            Text(stringResource(R.string.assistant_page_max_tokens_limit, assistant.maxTokens))
                        } else {
                            Text(stringResource(R.string.assistant_page_max_tokens_no_token_limit))
                        }
                    }
                )
            }
        }
 
        WxSectionHeader("背景", inset = 10.dp)
        Card(
            colors = CardDefaults.cardColors(containerColor = WxColors.card, contentColor = WxColors.t1),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, WxColors.cardBorder),
        ) {
            BackgroundPicker(
                modifier = Modifier.padding(8.dp),
                background = assistant.background,
                backgroundOpacity = assistant.backgroundOpacity,
                onUpdate = { background ->
                    onUpdate(
                        assistant.copy(
                            background = background
                        )
                    )
                }
            )
 
            if (assistant.background != null) {
                val backgroundOpacity = assistant.backgroundOpacity.coerceIn(0f, 1f)
                HorizontalDivider(thickness = 0.5.dp, color = WxColors.divider)
                FormItem(
                    modifier = Modifier.padding(8.dp),
                    label = {
                        Text(stringResource(R.string.assistant_page_background_opacity))
                    },
                    description = {
                        Text(stringResource(R.string.assistant_page_background_opacity_desc))
                    }
                ) {
                    Slider(
                        value = backgroundOpacity,
                        onValueChange = {
                            onUpdate(
                                assistant.copy(
                                    backgroundOpacity = it.toFixed(2).toFloatOrNull()?.coerceIn(0f, 1f) ?: 1.0f
                                )
                            )
                        },
                        valueRange = 0f..1f,
                        steps = 19,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = stringResource(
                            R.string.assistant_page_background_opacity_value,
                            (backgroundOpacity * 100).roundToInt()
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.75f),
                    )
                }
            }
        }
    }
}
 