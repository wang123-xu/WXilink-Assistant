import { BellRing, Check, Clock3, Compass, Landmark, LibraryBig, List, MessagesSquare } from '@lucide/vue'
import type { Mode } from './api'

export const reminderGroups = [
  { key: 'due', label: '已到期', icon: BellRing, empty: '暂无到期提醒。' },
  { key: 'upcoming', label: '待提醒', icon: Clock3, empty: '暂无待提醒事项。' },
  { key: 'completed', label: '已完成', icon: Check, empty: '暂无已完成的提醒。' },
] as const

export const reminderFilters = [
  { key: 'all', label: '全部提醒', icon: List },
  reminderGroups[1], reminderGroups[0], reminderGroups[2],
] as const
export type ReminderFilter = (typeof reminderFilters)[number]['key']

export const modes = {
  TRAVEL: {
    label: '旅行规划', icon: Compass, title: '下一站，去哪里？',
    description: '告诉我目的地、天数和预算。国内铁路行程还可以选单程或往返车次，把票价算进预算。',
    placeholder: '例如：两个人从上海去杭州玩 3 天，每人预算 1500 元…',
    suggestions: [
      { title: '京都 4 日慢游', detail: '寺社、咖啡馆与鸭川散步', prompt: '我想去京都玩 4 天，喜欢寺社、咖啡馆和散步，请给我一份节奏舒缓的行程和预算。' },
      { title: '成都周末美食', detail: '两天一夜，把成都吃明白', prompt: '帮我安排成都两天一夜的周末美食行程，两个人，人均预算 1000 元。' },
      { title: '带家人去云南', detail: '五日亲子旅行，少走回头路', prompt: '帮我规划云南 5 日亲子旅行，从昆明出发，尽量少换酒店，给出每日安排和大致预算。' },
      { title: '泉州古城漫步', detail: '3 天，闽南街巷和小吃', prompt: '我想去泉州玩 3 天，偏好古建筑、本地小吃和步行路线，请帮我规划。' },
      { title: '桂林山水骑行', detail: '4 天，山野和江边路线', prompt: '请规划桂林和阳朔 4 日游，想骑行、看山水，人均预算 2000 元。' },
      { title: '青岛海边周末', detail: '2 天，海岸线和咖啡馆', prompt: '我想去青岛玩 2 天，以海边散步、老城区和咖啡馆为主，帮我安排轻松一点的路线。' },
    ],
  },
  KNOWLEDGE: {
    label: '知识库问答', icon: LibraryBig, title: '想在知识库里找什么？',
    description: '直接提问。回复里的引用可以展开，查看对应资料和原文片段。',
    placeholder: '输入你想从团队资料中查找的问题…',
    suggestions: [
      { title: '查找办理流程', detail: '核对步骤和条件', prompt: '我想找一个具体事项的办理流程。请先问我事项名称，再根据共享资料回答并附引用。' },
      { title: '比较两份资料', detail: '列出一致处和差异', prompt: '我想比较两份共享资料。请先问我文档名称，再列出它们的一致处和差异。' },
      { title: '梳理项目资料', detail: '按主题找到相关原文', prompt: '请帮我归类指定项目的共享资料。先问我项目名称，再列出相关主题和出处。' },
      { title: '核对关键条款', detail: '定位条款的原文与出处', prompt: '我想核对共享资料里的一项规定。请先问我具体条款，再给出原文和引用。' },
      { title: '解释文档术语', detail: '在共享资料中找定义', prompt: '请按共享资料解释我提供的术语，并注明它们的定义来自哪里。' },
      { title: '找出报销要求', detail: '梳理费用标准和凭证', prompt: '知识库中的出差报销要求有哪些？请列出相关凭证、流程和出处。' },
    ],
  },
  CITY: {
    label: '城市认知', icon: Landmark, title: '想了解这座城市的什么？',
    description: '从城市资料中查找答案，回复会标明引用来源。',
    placeholder: '聊聊城市历史、景点、美食或当地习俗…',
    suggestions: [
      { title: '了解城市历史', detail: '从城市的来历聊起', prompt: '这座城市有哪些值得了解的历史？' },
      { title: '找一份美食清单', detail: '看看当地特色饮食', prompt: '这座城市有哪些本地特色美食？' },
      { title: '出游前做准备', detail: '了解当地习俗和注意事项', prompt: '第一次去这座城市游玩，需要注意什么？' },
    ],
  },
  CITY_GUIDE: {
    label: 'AI 城市指南', icon: Landmark, title: '想了解这座城市的什么？',
    description: '询问当地的景点、美食或住宿，也可以继续追问。',
    placeholder: '询问这座城市的景点、美食、住宿或出游建议…',
    suggestions: [
      { title: '了解当地美食', detail: '看看有哪些特色小吃', prompt: '这座城市有什么特色小吃？' },
      { title: '选合适的住宿区域', detail: '按逛吃、交通和安静程度比较', prompt: '第一次去这座城市，住在哪些区域比较方便？' },
    ],
  },
  CHAT: {
    label: '模型聊天', icon: MessagesSquare, title: '你想聊些什么？',
    description: '写下一个问题，或贴一段想分析的内容。',
    placeholder: '向模型提问，或粘贴需要分析的内容…',
    suggestions: [
      { title: '起草一封邮件', detail: '选好结构和语气', prompt: '帮我起草一封专业、简洁的邮件。先问我收件人、目的和需要传达的信息。' },
      { title: '分析一段代码', detail: '定位问题并解释原因', prompt: '我会贴一段代码，请帮我读懂它的逻辑，指出可能的问题和改法。' },
      { title: '学一个新概念', detail: '用简单的例子理解它', prompt: '用生活中的例子解释什么是机会成本。' },
      { title: '拆解复杂问题', detail: '找出前提和下一步', prompt: '帮我拆解一个复杂问题。先厘清目标与约束，再给出几个可验证的步骤。' },
      { title: '归纳一段资料', detail: '提取关键事实与待办', prompt: '我会贴一段文字，请提取关键事实、待确认事项与行动项。' },
      { title: '润色一段文字', detail: '让表达更简洁自然', prompt: '接下来我会发一段文字，帮我调整表达，让它更简洁自然。' },
    ],
  },
} satisfies Record<Mode, {
  label: string; icon: typeof Compass; title: string; description: string; placeholder: string
  suggestions: { title: string; detail: string; prompt: string }[]
}>

const dateFormatter = new Intl.DateTimeFormat('zh-CN', { month: 'short', day: 'numeric' })
const currencyFormatter = new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY', maximumFractionDigits: 0 })
const fractionalCurrencyFormatter = new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY', minimumFractionDigits: 2, maximumFractionDigits: 2 })

export function shortDate(value: string) {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '' : dateFormatter.format(date)
}

export function yuan(value: number) {
  return (Number.isInteger(value) ? currencyFormatter : fractionalCurrencyFormatter).format(value)
}
