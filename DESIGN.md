---
version: alpha
name: LLM Chat
description: Chinese AI workspace with an interactive sphere-based home and dedicated chat.
colors:
  workspace: "#0c1326"
  rail: "#111a31"
  composer: "#182340"
  text: "#f1f2fc"
  muted: "#b1bed9"
  primary: "#b3c8ff"
  receiving: "#89d7d2"
  waiting: "#ffd49c"
typography:
  sans:
    fontFamily: "Microsoft YaHei UI, PingFang SC, Noto Sans CJK SC, system-ui, sans-serif"
    fontSize: "14px"
  numbers:
    fontFamily: "Cascadia Mono, Consolas, Liberation Mono, monospace"
  travelDisplay:
    fontFamily: "Noto Serif CJK SC, Songti SC, STSong, SimSun, serif"
rounded:
  control: "9px"
  console: "16px"
components:
  workspace:
    backgroundColor: "{colors.workspace}"
    textColor: "{colors.text}"
  navigation:
    backgroundColor: "{colors.rail}"
  composer:
    backgroundColor: "{colors.composer}"
    rounded: "{rounded.console}"
  helper-text:
    textColor: "{colors.muted}"
  send:
    backgroundColor: "{colors.primary}"
  receiving-signal:
    backgroundColor: "{colors.receiving}"
  waiting-signal:
    backgroundColor: "{colors.waiting}"
omitted:
  - section: spacing
    reason: "The same fluid workspace layout owns mobile gutters and reading widths."
---

# LLM Chat

## Overview

简体中文 AI 工作台，品牌标题为 LLM Chat。像素都市首页的透明圆分别打开模型聊天、旅行规划、城市认知、定时提醒和微信连接。模型输入区借鉴信号台的结构，在输入框首行显示随编辑、等待和回复变化的波形及输入字数。管理台用于本机维护。

## Colors

普通网页的石墨蓝工作区由 `frontend/src/llm-chat.css` 的 `.app-shell` 与 `.app-shell--daylight` 定义昼夜语义变量。`--paper`、`--rail`、`--white`、`--ink`、`--muted` 和 `--accent` 分别用于画布、导航、输入框、前景、辅助文本和主操作。等待使用 `--waiting`，收到或完成使用 `--signal`。共用边界为 `--line`，焦点为 `--focus`。本机管理台沿用基础浅色界面。运行状态以直接的连接状态、文档计数和城市索引状态呈现，用户与模型配置使用原有表格和表单。

## Typography

中文无衬线系统字体用于导航、模型标题和消息。`--number-font` 用于波形输入计数。首页标题以斜体衬线强调，入口和功能标题用楷意字体。旅行模块使用平涂卡通人物与草坪。

## Layout

像素楼群共用一条基线，方窗夜间亮暖黄。日出日落与右上角滑块连动。标题淡入，透明圆依次浮入。各圆在独立周期内沿多方向漂动，悬停时稳定并展示对应的小幅放大预览。工作区用高对比文本呈现在简约画景上。桌面左栏显示新建、历史与模板，手机用底部模态抽屉。消息区独立滚动，输入框固定底部。

## Elevation & Depth

信号轨以固定高度留出空间。波形跟随输入长度、等待状态和已收到的文字变化。浏览器只在等待或加载时启动循环。阴影主要用于输入区和确认窗口，键盘焦点使用显式轮廓。

## Shapes

模型输入框采用 16px 圆角。常规控件沿用 9px 左右的圆角，移动布局缩减外边距以保留可读宽度。

## Components

`OrbitHome` 负责透明圆入口、拖拽和转场。`CityScene` 绘制像素日夜楼群。`WorkspaceScenery` 和 `CityLandmark` 提供 Bot、草坪、钟面和地标画景，微信二维码使用独立正视屏幕。`ReminderPanel` 负责新建、到期、完成与删除提醒。`ConversationSignal` 读取现有草稿、发送、回复与错误状态。`ExploreHome` 复用可换组的提示模板。`ConfirmDialog` 统一删除与解绑确认。旅行选项位于对应的助手消息内，历史选项保留文字，最新选项支持键盘和触屏操作。`ItineraryCard` 展示分日行程、铁路查询时间、已计费用与预算口径。更多城市查询使用城市名片旁的内联表单，修改城市复用同一表单，沿用聊天工作区的模型状态提示和消息格式。

## Do's and Don'ts

交互文案准确标注当前操作。让示例填入输入框并等待发送确认。波形承载可验证的会话阶段。
