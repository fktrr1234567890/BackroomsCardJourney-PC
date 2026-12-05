# 后室卡牌之旅 · Backrooms Card Journey

> 一款以「后室」为舞台的单人卡牌 Roguelike：在无尽的走廊里打牌、求生、往下走。
> A single-player card roguelike set in the Backrooms: play cards, survive, and descend.

![version](https://img.shields.io/badge/version-0.9.9-E8C547)
![platform](https://img.shields.io/badge/platform-Windows%20%7C%20Android-5AA8E0)
![license](https://img.shields.io/badge/license-MIT-8F8F8F)

---

## 中文

### 这是什么

《后室卡牌之旅》把后室的阈限走廊压缩成一副牌。每一层都是一次短局：寻找线索、击退徘徊者、破解这一层的规则，然后在灯灭之前继续往下。

- **前室教学 + 三层结构**：前室新手关 → 30 个正式层级 → 无限回廊 + 特殊层级
- **0.9.9 大版本**：角色选择与主菜单重做、战斗 HUD、按钮/怪物/主角动画、6 页教程、手柄与快捷键、异常因子；下一版 1.0.0 为正式版
- **手绘对局画面**：透视走廊、会闪的灯组、扇形手牌、事件条，全部矢量自绘
- **卡牌驱动**：战斗、防御、移动、精神、交易等八大类牌组，越稀有的牌附带越多机制
- **装备与商人**：回合结束时可能遇到商人，用金币换装备，最多携带四件
- **遇见的人**：幸存者、医生、士兵、商人、邪教徒、掠夺者，以及更多只在深层的面孔
- **每层都有自己的样子与声音**：背景配色、道具陈设与配乐随层级变化

### 运行

| 平台 | 方式 |
| --- | --- |
| Windows 10 / 11 | 下载 `windows-exe.zip` 解压后运行 `BackroomsCardJourney.exe` |
| Windows 7+（Java 8） | 下载 `win7-java8.zip`，安装 Java 8 后运行 `run-win7.bat` |
| 任意带 JRE 的系统 | 下载 `windows.zip`，`java -jar BackroomsCardJourney-pc-*.jar` |
| Android 8.0+ | 下载安卓仓库的 APK 包安装 |

### 操作

- 点击手牌打出：第一次点击放大看详情，第二次点击打出
- 点击怪物切换当前目标；左下角背包图标打开装备与道具
- 电脑快捷键：1~9 选牌、Q/E 切目标、空格结束回合、B 背包、M 菜单、T 教程、F11 全屏
- 手柄：A 确认/出牌、B 返回、X 预览、Y 结束回合、L1/R1 切目标、L2/R2 翻页

### 说明

- 存档位于用户目录，退出后可从主菜单「继续」进入
- 音效与音乐音量、界面亮度可在「选项」中调整
- 版本号带 `beta` 字样表示测试版，功能与数值仍在调整

### 反馈

请通过仓库的 Issues 提交问题，附上平台、版本号与复现步骤。

---

## English

### What it is

A compact roguelike about the Backrooms. Each level is a short run: search for clues, push back whatever is walking the corridor, learn the rules of the floor, and descend before the lights go out.

- **Structure**: 30 handcrafted levels, an endless corridor, and rare special floors that only appear in endless mode
- **Hand-drawn board**: perspective corridor, flickering lamps, fan-shaped hand, event bar — all vector-rendered
- **Card-driven**: eight categories of cards (combat, defense, movement, mental, trade, and more); rarer cards carry extra mechanics
- **Equipment and merchants**: a merchant may appear at the end of a turn; up to four pieces of gear can be carried
- **People you meet**: survivors, medics, soldiers, merchants, cultists, raiders — and faces that only show up deeper down
- **Every floor looks and sounds different**: palette, props and soundtrack change with the level

### Running

| Platform | How |
| --- | --- |
| Windows 10 / 11 | Unzip `windows-exe.zip` and run `BackroomsCardJourney.exe` |
| Windows 7+ (Java 8) | Unzip `win7-java8.zip`, install Java 8, run `run-win7.bat` |
| Any JRE | Unzip `windows.zip`, run `java -jar BackroomsCardJourney-pc-*.jar` |
| Android 8.0+ | Install the APK from the Android repository |

### Controls

- Click a card to play it; cards cost action points and refill at end of turn
- Click a monster to set the current target; the bag icon at bottom-left opens gear and items
- "End turn" at bottom-right advances time; the top-right shows the level or cycle count
- `Esc` opens the in-game menu

### Notes

- Saves live in the user directory; "Continue" on the main menu resumes a run
- Music, sound and brightness are adjustable in Options
- A `beta` suffix means a test build: values and features may still change

### Feedback

Open an issue on this repository with your platform, version and reproduction steps.

---

MIT License · 详见 `LICENSE`
