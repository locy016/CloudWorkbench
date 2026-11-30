const rules = [
  ['compare', /对比|比较|区别|差异|优缺点|差别|\b(vs\.?|versus|compare|difference)\b/i],
  ['travel', /旅行|行程|旅游|游玩|攻略|日游|itinerary|travel plan/i],
  ['tools', /清单|工具|开源软件|推荐软件|checklist|tool(?:s|kit)?\b/i],
  ['media', /图片|照片|影像|视频|插图|pictures?|photos?|videos?/i],
  ['event', /大选|选举|地震|洪水|停火|罢工|突发|最新消息|elections?|earthquake|ceasefire|breaking news/i],
  ['learn', /是什么|原理|什么是|解释|学习|入门|如何|what is|how does|explain|learn/i]
];
const clean = value => value.replace(/[？?。，!！]+$/g, '').trim();
export function planSearch(query) {
  const intent = rules.find(([, re]) => re.test(query))?.[0] ?? 'explore';
  const core = clean(query).replace(/^(请问|请介绍|请解释|帮我找|我想了解|什么是|如何理解|对比一下|比较一下|比较|对比|compare\s+|what is\s+|explain\s+)/i, '')
    .replace(/(?:有(?:什么|哪些)|的)?(?:区别|差异|不同|优缺点|差别)(?:是什么|有哪些|在哪(?:里)?)?$/u, '')
    .replace(/(?:是什么|的?原理|入门指南|有哪些|怎么样)$/u, '').trim() || clean(query);
  let subjects = intent === 'compare' ? core.split(/\s+(?:and|versus|vs\.?)\s+|[和与、]|相比|对比/i).map(clean).filter(Boolean).slice(0, 3) : [];
  if (!subjects.length) subjects = [core];
  if (intent === 'travel') subjects = [core.replace(/[一二三四五六七八九十两\d]+[天日].*$|旅行.*$|旅游.*$|行程.*$|游玩.*$|攻略.*$/u, '').trim() || core];
  const focus = subjects[0];
  const second = ({ compare: subjects.join(' '), travel: focus + ' 交通 景点', tools: focus + ' 文档',
    media: focus.replace(/图片|照片|影像|视频|插图/g, '').trim(), learn: focus + ' 应用',
    event: focus + (/\p{Script=Han}/u.test(focus) ? ' 进展' : ' latest'), explore: focus + ' overview' })[intent];
  return { intent, subjects, queries: [...new Set([query, ...subjects, second].filter(Boolean))].slice(0, 5) };
}
