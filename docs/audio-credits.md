# 音频来源与适配

背景音乐为用户选择的 **Childhood**（钢琴与弦乐），作者 **Scott Buckley**。

- 曲目及授权来源：https://www.scottbuckley.com.au/library/childhood/
- 原始音频：https://www.scottbuckley.com.au/library/wp-content/uploads/2019/01/sb_childhood.mp3
- 许可：Creative Commons Attribution 4.0 International（CC BY 4.0），https://creativecommons.org/licenses/by/4.0/
- 本应用适配：完整曲目转为单声道 Ogg Vorbis，调整响度及淡入淡出，以低音量循环播放。原始 MP3 保存在仓库外的素材目录。
- 应用内「设置 → 音乐来源与许可」提供曲名、作者、来源、许可链接和改动说明。许可不表示作者为本应用背书。

答对和答错音效由 `tools/prepare_audio_assets.py` 合成，分别为短促上行与柔和下行音，不使用第三方音效。

背景音乐与答题音效默认开启，分别保存开关。应用内切换页面共用一个播放器；进入后台后暂停，返回前台继续。失去音频焦点时暂停或降低音量。正确、错误音效只在新的判题动作发生时触发，恢复旧题状态不会重播。

素材准备命令：`python tools/prepare_audio_assets.py --source <本地原始音乐路径>`。需要 FFmpeg；正常 Android 构建使用已生成资源，不联网下载音乐。
