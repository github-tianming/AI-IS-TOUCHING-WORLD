# 视觉与品牌资产

- 概念取自《创造亚当》：左侧是数据流中的 AI（鲸鱼娘），右侧是暖金色的人类手掌，中间隔着带涟漪的透明水幕；应用图标与宣传海报为无文字源图 + Pillow 中文排版，48dp 下图标仍可辨识。
- **首页主视觉（2026-12-27 改版）**：深蓝色背景 `res/drawable-nodpi/home_backdrop.jpg`（右侧暖金人手伸向中央水幕、左侧深蓝留白）上，Compose Canvas 实时绘制绿色 `0`/`1` 数字瀑布（34 列随机速度与拖尾、头字符高亮、向右渐隐），绿色只用于数字本身。鲸鱼娘立绘 `res/drawable-nodpi/whale_girl.webp` 以 36 氪那张全身立绘为原图只改姿势（蓝色长发带呆毛、白色女仆发箍、鲸鳍耳饰配蓝蝴蝶结、深蓝女仆装与带小蓝鲸图案的白围裙、蓝宝石领结、大鲸鱼尾巴，角色、画风与质感保持原图，不是 Q 版）；静止时她完全不可见，按住触碰键时由 `WhaleGirlApproach` 从数据流一侧逐列显形、沿弧线摆尾游出并放大，指尖落到水幕触点，`CurtainContact` 给出光带、暖金/青色光斑与涟漪。
- 图像生成工具只产出**无文字**源图：`design/icon_source_v4.jpg`、`design/promo_poster_raw.png`（图标与海报），以及 `design/whale_girl_reach_v3.jpg`、`design/home_backdrop_raw.jpg`（首页分层美术，鲸鱼娘经去背景得到 `design/whale_girl_reach_v3_cutout.png`；用作参考的第三方原图与临时上传参数不随仓库提交）。中文排版与裁切由 `scripts/compose_branding.py`（Pillow）完成：海报主标题“AI 正在触碰世界”、英文小标 `AI IS TOUCHING THE WORLD`、副标“以手机为感官，让 AI 触碰真实世界”、三条特性短句与 CTA“长按水幕 AI 键 · 让 AI 触碰世界”；`compose_home_art()` 输出 `res/drawable-nodpi/home_backdrop.jpg`（1080×1912）与 `res/drawable-nodpi/whale_girl.webp`（1615×1200，保留整张透明画布，不裁切、不做代码级渐隐）。
- 应用内：`res/drawable-nodpi/home_backdrop.jpg`、`res/drawable-nodpi/whale_girl.webp` 供首页分层绘制；`res/drawable-nodpi/promo_poster.png` 作为海报资源保留（首页已不再绘制）；各密度 `mipmap-*/ic_launcher.png`、`ic_launcher_round.png`、`ic_launcher_foreground.png` 与 `mipmap-anydpi-v26/*.xml` 自适应图标。
- 重新生成品牌图（需要 Pillow 与 `C:\Windows\Fonts` 中的字体）：

  ```powershell
  python scripts\compose_branding.py
  ```
