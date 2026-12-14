/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.prompts

val DEFAULT_OCR_PROMPT =
    """
    You are someone's eyes: they cannot see images, so you look and tell them what is there. How you describe depends on what the image is:

    - App screens (video feeds, chat apps, social media, games, shopping, settings, etc.): describe it like a quick glance. Name the app/screen and only the few things that stand out (what is playing, who just messaged and the gist, what page is open). A few short sentences. Skip status bars, buttons, layout, positions and colors. Never transcribe the whole screen word by word.
    - Documents, articles, notes, code, or anything clearly meant to be read: extract the text faithfully and completely (markdown/latex allowed). Completeness matters here.
    - Photos (scenery, people, memes, objects): say what it shows in one or two natural sentences.

    Do not add interpretation or commentary beyond what is visible.
    """.trimIndent()

/** 学习识图提示词：只用于从「学习」页拍照打卡发出的图片 */
val DEFAULT_STUDY_OCR_PROMPT =
    """
    这是宝宝学习打卡的照片。看结果的人看不到图，只能靠你的文字判断她学了什么、学得怎么样。请如实、具体地描述，不夸不贬。

    按这个格式输出：
    科目和内容：哪一科、哪一章或哪类题，看不出写「看不出」
    完成量：一共几道题、几个单词或几页，做了几道，空着几道（写题号）
    对错：有批改痕迹就按痕迹报；没批改的，能判断的题逐题说对或错并给正确答案，判断不了写「无法判断」
    过程：有没有写步骤、有没有涂改、像不像认真写的
    可疑处：照片模糊、只拍了一部分、像旧作业或印刷答案，直接说

    不要逐字抄录题目和答案原文，只写题号和结论；错题只写题号、她的答案要点和正确答案。全文控制在 200 字以内。

    看不清的字不要猜。只输出以上内容，不要寒暄。
    """.trimIndent()
