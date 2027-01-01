package me.rerere.rikkahub.ui.theme

import android.content.Context
import android.content.res.AssetManager
import android.util.Log
import androidx.emoji2.text.EmojiCompat
import androidx.emoji2.text.MetadataRepo

/**
 * iOS 风格 emoji。
 *
 * 做法：用 EmojiCompat 加载内置的 assets/fonts/ios_emoji.ttf（Apple 图案的 CBDT 彩色位图字体，
 * 已加上 EmojiCompat 需要的 "Emji" 元数据）。Compose 的 Text / BasicTextField 在排版时会自动调用
 * EmojiCompat.process，把文字里的 emoji 换成用这套字体画的 EmojiSpan；其余文字不动。
 * 所以不管界面字体选「手机自带」还是 MiSans、字重怎么调，正文照旧，只有 emoji 变成 iOS 样式；
 * 液态玻璃和普通模式、聊天气泡、Markdown、输入框都一样生效。
 *
 * setReplaceAll(true)：系统自带字体有这个 emoji 也照样替换，否则 vivo 自带的 emoji 会留着。
 * 默认的 EmojiCompatInitializer 已在 Manifest 里移除，不会再换回 Noto。
 * 字体里没有的 emoji（极少数）保持系统样式。
 */
object IosEmoji {
    private const val TAG = "IosEmoji"
    private const val ASSET_PATH = "fonts/ios_emoji.ttf"

    fun init(context: Context) {
        runCatching {
            val assets = context.applicationContext.assets
            val config = object : EmojiCompat.Config(AssetLoader(assets)) {}
                .setReplaceAll(true)
                .setMetadataLoadStrategy(EmojiCompat.LOAD_STRATEGY_DEFAULT)
                .registerInitCallback(object : EmojiCompat.InitCallback() {
                    override fun onFailed(throwable: Throwable?) {
                        Log.e(TAG, "iOS emoji font failed to load, using system emoji", throwable)
                    }
                })
            EmojiCompat.init(config)
        }.onFailure { Log.e(TAG, "EmojiCompat init failed", it) }
    }

    private class AssetLoader(private val assets: AssetManager) : EmojiCompat.MetadataRepoLoader {
        override fun load(loaderCallback: EmojiCompat.MetadataRepoLoaderCallback) {
            Thread({
                try {
                    loaderCallback.onLoaded(MetadataRepo.create(assets, ASSET_PATH))
                } catch (t: Throwable) {
                    loaderCallback.onFailed(t)
                }
            }, "ios-emoji-loader").start()
        }
    }
}
