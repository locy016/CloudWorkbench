package cn.xux.cloudworkbench

import cn.xux.cloudworkbench.HistoryLens.*

internal val earlyChinaPeriods = listOf(
    RegionalPeriod("paleo", "旧石器时代", "早更新世至约一万年前",
        "周口店洞穴中叠压的化石、石器与动物骨骼，记录了华北人群长期活动的环境。各地进入农业生活的时间有先有后。"),
    RegionalPeriod("neolithic", "新石器时代的区域文化", "约距今一万年起",
        "黄河流域的粟作、长江流域的稻作各有形成过程。村落中的房址、墓地与作坊，让人看到家庭生产如何逐渐与跨聚落协作相连。"),
    RegionalPeriod("xia", "夏与二里头文化", "传统纪年约前21—前16世纪",
        "传世文献记述夏的世系；考古发掘能独立确认的是中原早期大型聚落、宫殿区与手工业。两类材料的年代和名称需要分别辨认。"),
    RegionalPeriod("shang", "商", "约前16世纪—前11世纪",
        "早期商城的城垣和作坊与晚商安阳的王陵、甲骨相互补充。商王可动员方国参与战争或进贡，与周边的关系也会随时局改变。"),
    RegionalPeriod("zhou", "西周", "约前1046—前771年",
        "周灭商后以王畿为中心，把亲族与功臣分封到各地。诸侯承担朝觐、征役等义务，王室借礼器、册命和宗族关系维持秩序。"),
    RegionalPeriod("spring", "东周 · 春秋", "前770—前476年（常用分期）",
        "周王与各国国君并存。齐、晋、楚等通过结盟、会盟与战争争夺主导权，卿大夫家族也在国内掌握土地和军队。"),
    RegionalPeriod("warring", "东周 · 战国", "前475—前221年（常用分期）",
        "魏、赵、韩、齐、楚、燕、秦等国竞相整顿赋税和兵役。周王室在前256年结束，七国之间的竞争又持续了三十余年。"),
    RegionalPeriod("qin", "秦", "前221—前207年",
        "秦将战国时代形成的县制、户籍和法律推广到新征服地区。统一文字与度量衡便利公文、征收和交易，大规模工程及征役也加深了社会压力。"),
    RegionalPeriod("han", "西汉", "前202年称帝—公元9年",
        "汉初保留郡与诸侯王国，借休养生息恢复田户。此后朝廷逐步削弱王国，并把征税、边郡供给与通往西域的道路连成一体。"),
    RegionalPeriod("xin", "王莽新朝与两汉之际", "公元9—25年",
        "王莽于9年代汉，改国号为新。货币、土地与奴婢制度的变动遇到地方利益、灾荒和执行能力的限制。23年新朝覆亡后，帝位归属仍有争夺。"),
    RegionalPeriod("eastern-han", "东汉", "25—220年",
        "洛阳成为新的政治中心。朝廷与地方豪族合作恢复秩序，庄园经济发展；到晚期，宫廷权力争斗、起事和地方领兵逐步瓦解中央权威。"),
    RegionalPeriod("three", "三国 · 曹魏、蜀汉、孙吴", "220—280年",
        "曹魏以中原为重心，蜀汉凭益州立国，孙吴经营长江中下游。三国有各自的建国和终结年份，鼎立局面与整个三国时期的起讫并不重合。"),
    RegionalPeriod("west-jin", "西晋", "265—316年",
        "司马氏代魏后沿用洛阳为都，灭吴后短暂统一。宗室诸王相互用兵，地方军政力量脱离朝廷，北方社会在长期战乱中重新组织。"),
    RegionalPeriod("division", "十六国与北方诸政权", "304—439年",
        "成汉据蜀，前赵、后赵相继控制北方部分地区，前燕、前秦及河西诸凉各有兴衰。“十六国”是后世概称。各政权的疆域经常重叠，同时期江南先后处于西晋、东晋和刘宋统治之下。"),
    RegionalPeriod("east-jin", "东晋", "317—420年",
        "司马睿在建康建立东晋，皇室需依赖南渡士族与江南大族。长江既承担防御和水运，也连接农业开发、迁民安置与新的文化中心。"),
    RegionalPeriod("north", "北朝 · 北魏至北周", "386—581年",
        "北魏先以平城为中心，后迁洛阳。分裂后东魏、西魏对峙，再由北齐、北周取代；制度和官员网络延续到隋唐。"),
    RegionalPeriod("south", "南朝 · 宋、齐、梁、陈", "420—589年",
        "刘宋、南齐、梁、陈先后以建康为都。江南农业、制瓷与城市贸易成长，宫廷和寺院也成为诗文、造像与学术活动的中心。"),
    RegionalPeriod("sui", "隋", "581—618年",
        "隋先在北方建国，589年灭陈。长安、洛阳和运河把原先分属南北的财政与粮运连到一起；大规模营建和出征也把沉重的劳役转嫁给民户。"),
    RegionalPeriod("tang", "唐与武周", "618—907年，武周为690—705年",
        "唐前期以长安、洛阳为政治中心，官员由门荫、科举等途径入仕。安史之乱改变军政格局，朝廷越来越依靠江淮赋税，地方藩镇的权力持续扩大。"),
    RegionalPeriod("tubo", "吐蕃与唐代高原交流", "约7世纪初—9世纪中叶",
        "吐蕃在青藏高原形成政治中心，与唐、南诏及中亚各地既有交往也有冲突。高原佛教、文书和交通路线保存了不同于中原宫廷的历史线索。"),
    RegionalPeriod("bohai", "渤海国", "698—926年",
        "大祚荣在东北建立政权，713年受唐册封为渤海郡王。渤海与唐、契丹、朝鲜半岛及日本列岛之间有使节和贸易往来。"),
    RegionalPeriod("nanzhao", "南诏与大理国", "8世纪—1253年，其间有政权更替",
        "洱海地区形成了连接川滇、青藏高原和东南亚的政治中心。南诏与大理之间还经历数个短期政权，王室与地方大族的关系不断重组。"),
    RegionalPeriod("five", "五代 · 后梁、后唐、后晋、后汉、后周", "907—960年",
        "中原五朝依次更替，开封和洛阳先后成为政治中心。握有军队和税源的节度使能左右皇位，北方还与崛起的契丹持续互动。"),
    RegionalPeriod("ten", "十国 · 江南、巴蜀、岭南与北汉", "约10世纪，北汉至979年",
        "吴、南唐、吴越、闽、楚、南汉、荆南、前蜀、后蜀和北汉分布在不同区域。十国有的先后相继，有的同时存在，北汉还在北方。"),
    RegionalPeriod("liao", "辽 · 契丹", "916—1125年",
        "契丹政权以草原和农耕地区为共同基础，用不同制度管理部族与州县。辽与北宋长期并存；此处以阿保机称帝为起点。"),
    RegionalPeriod("song", "北宋", "960—1127年",
        "开封依靠河运维持庞大人口。朝廷收束地方军权，以文官治理州县；城市商业、印刷传播与科举共同扩大了读书人和市场的影响。"),
    RegionalPeriod("xia-west", "西夏 · 党项", "1038—1227年",
        "党项统治者以兴庆府为政治中心，控制宁夏平原与河西部分商路，在宋、辽、金之间经营自己的制度、文字和佛教文化。"),
    RegionalPeriod("jin-jurchen", "金 · 女真", "1115—1234年",
        "完颜阿骨打建立金，先灭辽，再占领北宋都城。金继承华北州县行政，同时保留女真军户组织，与南宋长期分治。"),
    RegionalPeriod("southern-song", "南宋", "1127—1279年",
        "临安集中了宫廷、市场与印刷作坊，江南财赋和海上贸易支撑国家。宋与金隔境对峙，金亡后又面对蒙古与元的扩张。"),
    RegionalPeriod("mongol", "蒙古兴起与大蒙古国", "1206年起，13世纪分化为多个汗国",
        "蒙古草原诸部整合后，征服与驿路改变了欧亚交通。蒙古诸汗国与忽必烈建立的元朝既有共同渊源，也有各自的继承和治理体系。"),
    RegionalPeriod("yuan", "元", "1271年定国号—1368年退出大都",
        "忽必烈定国号为元后继续征宋，1279年完成对南宋的征服。行省、驿站与漕运把边地和都城连起来；1368年以后，北方仍有北元政权。"),
    RegionalPeriod("ming", "明", "1368—1644年",
        "明初从南京组织地方户籍与赋役，永乐时迁都北京。中后期市镇、出版和跨海贸易兴盛，朝廷财政却面临边防支出、灾荒和征收困难。"),
    RegionalPeriod("qing-early", "后金与清前中期", "1616年后金建立—19世纪前期",
        "努尔哈赤建立后金，皇太极于1636年改国号为清。入关后的清廷并用八旗、绿营、州县与多种边疆治理制度，其统治范围经历长期扩展。"),
    RegionalPeriod("southern-ming", "南明与明郑", "1644—1662年南明，台湾郑氏至1683年",
        "北京明廷覆亡后，南京、福建和西南相继出现奉明宗室的政权。沿海郑氏凭舰队和贸易网络持续活动，海峡两岸的变局与大陆易代有不同节奏。"),
    RegionalPeriod("qing", "晚清", "约1840—1912年",
        "战争、通商条约和内乱使清廷同时面对财政、军事与外交危机。自强事业、变法和新政引入新机构，地方督抚、商人、学生和革命团体相继参与政治。"),
    RegionalPeriod("republic", "中华民国在大陆时期", "1912—1949年",
        "共和建立后的中央政府、地方军政力量和政党持续角力。新文化运动、全面抗战与战后内战分别改变了政治参与、人口流动与国家财政。1949年以大陆政权更替为此段终点。")
)

internal val chinaPeriodGroups = mapOf(
    "夏朝" to setOf("xia"), "商朝" to setOf("shang"), "周朝" to setOf("zhou", "spring", "warring"),
    "秦朝" to setOf("qin"), "汉朝" to setOf("han", "eastern-han"), "晋朝" to setOf("west-jin", "east-jin"),
    "隋朝" to setOf("sui"), "唐朝" to setOf("tang"), "辽朝" to setOf("liao"), "金朝" to setOf("jin-jurchen"),
    "宋朝" to setOf("song", "southern-song"), "元朝" to setOf("yuan"), "明朝" to setOf("ming", "southern-ming"),
    "清朝" to setOf("qing-early", "qing"),
    "两汉" to setOf("han", "eastern-han"),
    "两晋" to setOf("west-jin", "east-jin"),
    "南北朝" to setOf("south", "north"),
    "魏晋南北朝" to setOf("three", "west-jin", "division", "east-jin", "south", "north"),
    "三国两晋南北朝" to setOf("three", "west-jin", "division", "east-jin", "south", "north"),
    "五代十国" to setOf("five", "ten"),
    "两宋" to setOf("song", "southern-song"),
    "辽宋夏金" to setOf("liao", "song", "xia-west", "jin-jurchen", "southern-song")
)

private object ChinaSources {
    val xinCurrency = TrailSource("中国国家博物馆 · 王莽钱币",
        "https://www.chnmuseum.cn/zp/zpml/hb/202008/t20200824_247119.shtml")
    val salt = TrailSource("桓宽《盐铁论》卷一 · 识典古籍",
        "https://www.shidianguji.com/book/NGJ892411999016532223595/chapter/1lvcubjd2ept7")
    val songIdeas = TrailSource("福建省人民政府 · 福建书院的萌芽与繁盛",
        "https://www.fujian.gov.cn/zwgk/ztzl/sxzygwzxsgzx/zx/202603/t20260317_7112069.htm")
    val zhoukoudian = TrailSource("联合国教科文组织 · 周口店北京人遗址",
        "https://whc.unesco.org/en/list/449/")
    val yinxu = TrailSource("联合国教科文组织 · 殷墟",
        "https://whc.unesco.org/en/list/1114/")
    val hanMet = TrailSource("大都会艺术博物馆 · 汉代",
        "https://www.metmuseum.org/essays/han-dynasty-206-b-c-220-a-d")
    val met5 = TrailSource("大都会艺术博物馆 · 中国公元1至500年",
        "https://www.metmuseum.org/zh/toah/ht/05/eac.html")
    val met6 = TrailSource("大都会艺术博物馆 · 中国公元500至1000年",
        "https://www.metmuseum.org/zh/toah/ht/06/eac.html")
    val met7 = TrailSource("大都会艺术博物馆 · 中国公元1000至1400年",
        "https://artistproject.metmuseum.org/toah/ht/07/eac.html")
    val lhasa = TrailSource("联合国教科文组织 · 布达拉宫历史建筑群与大昭寺",
        "https://whc.unesco.org/en/list/707/")
    val treaty = TrailSource("拉萨市人民政府 · 唐蕃会盟碑",
        "https://www.lasa.gov.cn/lasa/lsyw/201303/783313ce2be94305990355d26f730123.shtml")
    val dali = TrailSource("大理市人民政府 · 大理苍洱古迹",
        "https://www.yndali.gov.cn/dlsrmzf/c106679/pc/content/1983711388713979904/content_1983711388713979904.html")
    val bohai = TrailSource("黑龙江省文化和旅游厅 · 渤海上京龙泉府遗址",
        "https://wlt.hlj.gov.cn/wlt/c114161/202005/c00_31102124.shtml")
    val songreform = TrailSource("中国社会科学网 · 熙宁初年的青苗法争论",
        "https://www.cssn.cn/dkzgxp/zgxp_zgshkx/2023nd8q/202309/t20230920_5686935.shtml")
    val xixia = TrailSource("联合国教科文组织 · 西夏陵",
        "https://whc.unesco.org/en/list/1736/")
    val quanzhou = TrailSource("联合国教科文组织 · 宋元中国的世界海洋商贸中心泉州",
        "https://whc.unesco.org/en/list/1561/")
    val xanadu = TrailSource("联合国教科文组织 · 元上都遗址",
        "https://whc.unesco.org/en/list/1389/")
    val canal = TrailSource("联合国教科文组织 · 大运河",
        "https://whc.unesco.org/en/list/1443/")
    val kangxi = TrailSource("故宫博物院 · 康熙皇帝",
        "https://www.dpm.org.cn/court/lineage/226256.html")
    val nanming = TrailSource("故宫博物院 · 南明政权的兴亡",
        "https://www.dpm.org.cn/court/event/159928.html")
    val zheng = TrailSource("故宫博物院 · 郑成功",
        "https://www.dpm.org.cn/lemmas/242403.html")
    val fuxing = TrailSource("中国国家博物馆 · 复兴之路",
        "https://www.chnmuseum.cn/portals/0/web/zt/fuxing/intro.html")
    val modern = TrailSource("哥伦比亚大学 · 中国与东亚，1900—1950年",
        "https://afe.easia.columbia.edu/main_pop/kpct/kp_1900-1950.htm")
    val n1 = TrailSource("中国国家博物馆 · 远古时期",
        "https://www.chnmuseum.cn/portals/0/web/zt/gudai/detail1.html")
    val n2 = TrailSource("中国国家博物馆 · 夏商西周",
        "https://www.chnmuseum.cn/portals/0/web/zt/gudai/detail2.html")
    val n3 = TrailSource("中国国家博物馆 · 春秋战国",
        "https://www.chnmuseum.cn/portals/0/web/zt/gudai/detail3.html")
    val n4 = TrailSource("中国国家博物馆 · 秦汉",
        "https://www.chnmuseum.cn/portals/0/web/zt/gudai/detail4.html")
    val n5 = TrailSource("中国国家博物馆 · 三国两晋南北朝",
        "https://www.chnmuseum.cn/portals/0/web/zt/gudai/detail5.html")
    val n6 = TrailSource("中国国家博物馆 · 隋唐五代",
        "https://www.chnmuseum.cn/portals/0/web/zt/gudai/detail6.html")
    val n7 = TrailSource("中国国家博物馆 · 辽宋夏金元",
        "https://www.chnmuseum.cn/portals/0/web/zt/gudai/detail7.html")
    val n8 = TrailSource("中国国家博物馆 · 明清",
        "https://www.chnmuseum.cn/portals/0/web/zt/gudai/detail8.html")
}

private fun record(period: String, year: Int, lens: HistoryLens, date: String, title: String, detail: String,
    source: TrailSource) = HistoryEvent(HistoryRegion.China, lens, period, date, title, detail, source.label, source.url, sortYear = year)

// These longer regional readings supplement the representative events used for world comparisons.
internal val chinaRegionalReadings = listOf(
    record("paleo", -500000, Technology, "距今数十万年", "周口店的人群怎样利用石料",
        "古人从附近取得石料，敲击形成刃口。研究者把同一地层的石片、动物化石和沉积物放在一起，判断当时的人群活动与环境变化。", ChinaSources.zhoukoudian),

    record("neolithic", -4500, Society, "约前五千纪至前三千纪", "仰韶村落中的居住、制陶与埋葬",
        "黄河中游的仰韶遗址留下房址、窖穴、陶窑和墓地。彩陶上的纹样在不同聚落之间流传，器形与埋葬习俗又保留了地方差异。", ChinaSources.n1),

    record("xia", -2000, Technology, "约前二千纪初", "从龙山晚期城址到青铜时代中心",
        "中原多处城址的兴衰显示，权力中心曾在不同地点转移。到二里头时期，宫殿区、道路和铸铜作坊更集中。遗址的先后可用地层和测年研究，传世王表则属于另一类证据。", ChinaSources.n2),
    record("xia", -1700, Society, "约前二千纪前半叶", "二里头的道路、宫殿与铸铜作坊",
        "偃师二里头的道路划出宫殿与作坊区域；青铜礼器和绿松石制品显示部分工匠承担专门工作。遗址尚未发现可据以自称“夏”的同期文字，不能仅凭宫殿确认王名与世系。", ChinaSources.n2),

    record("shang", -1500, Technology, "约前二千纪中叶", "从郑州商城看早商的手工业",
        "夯土城垣之外分布铸铜、制骨等作坊。陶范的制作、合范与浇铸需要多道工序，废料和半成品帮助复原器物从原料到成器的过程。", ChinaSources.n2),
    record("shang", -1250, Governance, "晚商，约前13世纪起", "从早期商城到以殷墟为中心的王室",
        "安阳小屯一带的宫殿宗庙、王陵与聚落共同构成晚商中心。甲骨中有关于收成、出行、方国和战事的记录，说明王室的日常决策与周边人群密切相关。", ChinaSources.yinxu),
    record("shang", -1200, Society, "约前13—前12世纪", "妇好墓把卜辞里的人名与实物联系起来",
        "安阳妇好墓随葬铜器、玉器和兵器，部分器物铭有妇好之名；卜辞还记下她参与祭祀与军事活动。将文字和同一座墓的组合对读，可以观察晚商贵族女性承担的不同职责。", ChinaSources.yinxu),

    record("zhou", -1046, Governance, "约前11世纪", "周人如何维系新封的诸侯国",
        "诸侯在封地营建城邑，周王通过赏赐与册命确定受命者的职责。青铜器铭文把某次任命或授田铸在器内，让受命家族在祭祀时重申其来历。", ChinaSources.n2),
    record("zhou", -850, Society, "西周中晚期", "一件礼器为何记下赏赐和土地",
        "部分青铜器把王命、赏赐或土地交割写入铭文。器物用于家族祭礼，也替后代保存可反复援引的记忆；铭文多出自贵族，普通人的生活还需结合聚落和墓葬材料观察。", ChinaSources.n2),
    record("zhou", -771, Governance, "前771—前770年", "从宗周到洛邑",
        "西部王都陷落后，周平王东迁洛邑。王室仍保有名号，却更依赖诸侯保障军事与财政；此后盟会的召集与地方用兵更多掌握在强国手中。", ChinaSources.n3),

    record("spring", -650, Governance, "前7世纪起", "盟会把众多诸侯拉进同一场谈判",
        "齐桓公、晋文公先后召集诸侯。在会盟中约定救援、军事行动与各方名分，盟主必须用军力和粮饷兑现承诺，盟约也会随强弱改变。", ChinaSources.n3),
    record("spring", -500, Ideas, "春秋晚期", "孔子与门人讨论如何为政",
        "孔子在鲁国及周边诸侯国活动，与门人反复讨论礼、仁和为政者的责任。师生问答由后学整理传习，使知识传播获得了宫廷之外的途径。", ChinaSources.n3),

    record("warring", -356, Governance, "前4世纪中叶", "商鞅变法把户籍、县与军功联系起来",
        "秦国分阶段推行变法，以县管理地方，编户并奖励耕织和军功。国家借这些制度直接征税、征兵；普通家庭的身份和负担也随之改变。", ChinaSources.n3),
    record("warring", -300, Economy, "战国中后期", "铁农具、水利与各国市场",
        "铁制农具与大型灌溉工程扩大了部分地区的耕作条件。刀币、布币等不同货币则反映出各地市场的联系与差异，物资跨境流动早于政治统一。", ChinaSources.n3),

    record("qin", -214, Society, "秦始皇时期", "出土简牍中的小吏、民户与劳役",
        "除诏书和陵墓外，县廷简牍保存了调粮、追查逃亡和传递公文的细节。统一制度能否运转，取决于各县能否及时登记人口、交接物资并向上级回报。", ChinaSources.n4),
    record("qin", -210, Technology, "前3世纪末", "从权量铭文看统一标准如何落地",
        "官府在量器与衡器上刻写统一标准的诏书。地方官吏由此可以校核仓储、租税和交易所用的尺度；出土秦简还保留了文书移交与考核的具体规则。", ChinaSources.n4),
    record("qin", -209, Governance, "前209—前202年", "从大泽乡起事到楚汉争夺",
        "陈胜、吴广起事后，各地反秦力量扩张。前207年秦王子婴投降；项羽随后分封诸王，刘邦与项羽继续争夺天下，直到前202年刘邦称帝。", ChinaSources.n4),

    record("han", -180, Economy, "前2世纪前半叶", "文景时期怎样恢复田户生计",
        "朝廷减轻部分田租、徭役和刑罚，给战乱后的农户积累粮食和恢复生产的时间。中央同时面对诸侯王国势力增长，景帝时期爆发七国之乱。", ChinaSources.n4),
    record("han", -138, Economy, "前2世纪后半叶", "张骞出使与河西交通",
        "张骞带回中亚诸国的见闻。随后汉在河西设置郡县、屯田和驿传；丝织品、马匹、作物与使者沿多段路线移动，各地商人接力完成远程交换。", ChinaSources.hanMet),
    record("han", -81, Economy, "前81年", "盐铁会议讨论国家怎样筹措边费",
        "朝廷召集贤良文学问政，盐铁经营成为争论焦点。一方看重边防经费与物资供应，另一方关切官营对民间生计的影响；后来编成的《盐铁论》留下争论的文字。", ChinaSources.salt),

    record("xin", 9, Economy, "9—23年", "币制反复给市场带来什么困难",
        "王莽改革先后发行大泉、布币等不同形制的钱，法定面值与金属价值差距很大。商人要辨别新旧钱能否流通，民间持币者还承担兑换损失。把实物并排比较，可以看出短期内币制变化之频。", ChinaSources.xinCurrency),
    record("xin", 23, Governance, "23—25年及以后", "更始政权与刘秀的兴起",
        "绿林、赤眉等力量在灾荒和起事中扩张。长安陷落结束了新朝，刘秀于25年称帝，以洛阳为都，此后仍用了多年才逐步消灭割据势力。", ChinaSources.hanMet),

    record("eastern-han", 25, Governance, "建武时期，25—57年", "光武帝如何重建洛阳朝廷",
        "刘秀以洛阳为都，沿用汉的官僚和郡县制度。战争之后重新核实田地和户口遇到地方豪强阻力，说明中央政权的恢复仍取决于如何与地方社会打交道。", ChinaSources.n4),
    record("eastern-han", 105, Technology, "约105年", "纸张从早期实物走向广泛使用",
        "西汉遗址已出土早期纸。东汉蔡伦与宫廷作坊改进以树皮、麻料等制纸的工艺，原料和制作条件的变化有助于书写材料逐渐普及。", ChinaSources.n4),
    record("eastern-han", 184, Governance, "184—220年", "从黄巾起事到汉廷失去地方军权",
        "镇压黄巾起事需要地方官和将领自行募集兵力。战事结束后，这些力量继续掌握军队与地盘；献帝时期政令受制于强臣，220年曹丕代汉。", ChinaSources.hanMet),

    record("three", 220, Governance, "220、221、229年", "魏、蜀、吴先后称帝",
        "曹丕于洛阳代汉，刘备次年在成都称帝；孙权于229年称帝，随后定都建业。曹魏以汉魏禅让解释皇位更替，蜀汉以延续汉室自居，孙吴则依托江东军政力量建立自己的朝廷。", ChinaSources.n5),
    record("three", 263, Governance, "263—280年", "蜀、魏、吴怎样先后退出历史舞台",
        "魏军于263年灭蜀。265年司马炎代魏建立晋，江东仍由吴统治。直到280年晋军进入建业，三国分立才告结束。", ChinaSources.n5),

    record("west-jin", 280, Society, "280年以后", "统一后的士族与地方秩序",
        "掌握田产、教育和人际网络的家族在选官与乡里事务中占有优势。朝廷对宗室的分封，又让部分诸王得以直接调动地方军队。", ChinaSources.n5),
    record("west-jin", 291, Governance, "291—316年", "八王之乱到两京失守",
        "宗室长期争夺朝政，进一步消耗中央兵力。311年洛阳失陷，316年长安失守；部分士民南渡，与江南地方家族共同塑造新的政权。", ChinaSources.n5),

    record("division", 304, Society, "4世纪初至中叶", "战乱中的迁徙与河西走廊",
        "人口流向江南、河西和辽东等地。河西城镇依托驿路、绿洲与灌溉维持生产，移民、商旅与僧人又为当地带来典籍、技术和宗教传统。", ChinaSources.n5),
    record("division", 383, Governance, "383—439年", "淝水之后，北方再度分立",
        "前秦曾控制北方广大地区，淝水之战后迅速分裂。拓跋鲜卑建立的北魏随后扩展势力，439年灭北凉，北方的大规模分立告一段落。", ChinaSources.n5),

    record("east-jin", 317, Society, "4世纪", "侨州郡怎样安置南渡人口",
        "朝廷在南方设置沿用北方地名的侨州郡县，部分迁民保留原籍身份。随着定居延长，核实户籍、编入当地赋役系统成为政府与大族之间反复协商的问题。", ChinaSources.n5),
    record("east-jin", 420, Governance, "东晋末年", "北府兵将领取代晋室",
        "掌握北府兵的刘裕在平定内乱与北伐中扩大权力。420年他代晋建宋，建康仍是都城，江南政治从东晋进入南朝。", ChinaSources.n5),

    record("north", 494, Ideas, "5世纪后半叶", "由平城云冈到洛阳龙门",
        "北魏皇室支持在平城附近开凿云冈石窟。孝文帝迁都洛阳后，龙门亦大规模开窟；造像衣纹、供养人题记和石窟选址，反映宫廷赞助与地方信仰的变化。", ChinaSources.met5),
    record("north", 534, Governance, "534—581年", "东魏、西魏和继起的北齐、北周",
        "北魏分裂，东部以邺为中心，西部以长安为中心。北齐、北周先后取代两魏，577年北周灭北齐。581年杨坚代北周建立隋。", ChinaSources.met6),

    record("south", 420, Governance, "420—502年", "刘宋与南齐先后立国",
        "刘裕建立的宋与后来的赵宋相隔数百年。479年萧道成建齐，502年萧衍建立梁；都城的延续掩盖不了军人、皇室与士族之间权力的重新分配。", ChinaSources.n5),
    record("south", 548, Society, "548—589年", "侯景之乱与建康的重建",
        "梁末战乱重创建康，人口和粮食供应受到破坏。557年陈霸先建陈，控制的地域较梁盛时缩小；589年隋军进入建康，南北重归一个中央政权。", ChinaSources.n5),

    record("sui", 581, Governance, "581—604年", "开皇时期重建统一行政",
        "隋文帝整顿州县和户籍，以中央任命的地方官治理新并入的地区。核定户口既影响田地和租调的分配，也决定了朝廷可以调动的人力。", ChinaSources.n6),
    record("sui", 605, Economy, "7世纪初", "洛阳仓储怎样支撑南北转运",
        "运河各段把江淮粮食接入黄河流域，沿线粮仓为转运和赈济提供储备。对都城而言这是稳定粮源，对沿河家庭而言则意味着开渠、维护河道与运输的役使。", ChinaSources.canal),
    record("sui", 612, Society, "612—618年", "连续征役与隋末动荡",
        "隋炀帝时期，运粮、筑城与多次远征叠加。逃亡与起事增多后，各地豪强转而自保，中央难以维持供给。618年隋炀帝死于江都，李渊在长安建唐。", ChinaSources.n6),

    record("tang", 626, Governance, "贞观时期，627—649年", "唐太宗如何维持新王朝",
        "平定地方势力后，朝廷整顿州县，借律令与中央各部门分工处理政务。贞观政治所强调的纳谏，同时建立在户籍、赋役与地方官报告的日常工作之上。", ChinaSources.n6),
    record("tang", 690, Governance, "690—705年", "武则天在洛阳建立武周",
        "武则天在高宗在位时参与朝政，高宗去世后以皇太后身份临朝。690年她称帝，改国号为周，以洛阳为神都。她通过选官与宫廷政治重组支持力量；705年唐中宗复位，恢复唐国号。", ChinaSources.met6),
    record("tang", 713, Society, "开元至天宝前期，8世纪上半叶", "长安市场里的跨地域生活",
        "往来于商路的粟特人和其他商旅把不同服饰、乐舞、器物带到唐代城市。墓葬俑、壁画与金银器把这些接触具体地留在宴饮、出行和表演场景中。", ChinaSources.n6),
    record("tang", 755, Economy, "755—763年及以后", "安史之乱改变帝国的粮饷来源",
        "叛乱重创北方，平乱又依赖地方军镇。朝廷更倚重江淮的粮赋和运河；780年推行两税法，按户等、田产等因素征收，夏秋两次缴纳，回应原有户籍赋役制度的松动。", ChinaSources.n6),
    record("tang", 800, Ideas, "8—9世纪", "诗歌从宴集、旅途写到战乱和日常",
        "唐代科举、朋友赠答与抄写传诵提供了不同的写作场合。李白、杜甫、白居易生活在不同时段，他们的作品分别留下漫游、战乱流徙与城市生活的具体经验。", ChinaSources.n6),
    record("tang", 875, Governance, "9世纪末至907年", "晚唐朝廷失去对军镇的控制",
        "黄巢起事横跨多地，地方将领在镇压和争夺地盘中坐大。朱温控制朝廷后于907年代唐建后梁，中原进入短期王朝连续更换的五代。", ChinaSources.met6),

    record("tubo", 641, Ideas, "7世纪", "拉萨寺院与不同地区的工艺",
        "松赞干布时期，王室通过联姻与周边保持联系。拉萨早期寺院的营建汇集了高原、尼泊尔与中原工艺，后来不断扩建，今天的建筑保留了多层历史。", ChinaSources.lhasa),
    record("tubo", 821, Governance, "821—823年", "唐蕃会盟留下双语碑铭",
        "唐与吐蕃分别举行会盟，拉萨碑刻用汉、藏两种文字记载盟约。双方约定边境安宁与使节往来，石刻让后人能够比较两种文字怎样表述同一安排。", ChinaSources.treaty),

    record("bohai", 755, Society, "8世纪中叶以后", "上京龙泉府怎样布局城市",
        "上京遗址可以辨认宫城、皇城、外城和纵横街道。宫殿基址、瓦当与寺院遗存显示，营城者借鉴唐代都城设计，同时利用当地地形和建筑材料。926年契丹灭渤海。", ChinaSources.bohai),

    record("nanzhao", 738, Governance, "8—9世纪", "南诏在洱海地区兴起",
        "蒙氏整合洱海周边势力，以太和城等地为中心。南诏先后与唐、吐蕃结盟或交战，在通往川西和东南亚的道路上争取资源与政治空间。", ChinaSources.dali),
    record("nanzhao", 937, Ideas, "937—1253年", "大理国的佛教与王室赞助",
        "段氏建立大理国后，佛教与宫廷仪礼、造像和寺院营造关系紧密。1253年蒙古军进入大理，此后段氏家族仍在地方治理中发挥作用。", ChinaSources.dali),

    record("five", 907, Governance, "907—947年", "后梁、后唐与后晋争夺中原",
        "朱温建后梁，李存勖于923年灭梁建后唐。936年石敬瑭借契丹之力建后晋，燕云十六州转归契丹；此后宋、辽的边界问题有了新的地理背景。", ChinaSources.n6),
    record("five", 947, Governance, "947—960年", "从后汉、后周到北宋",
        "刘知远建立后汉。951年郭威建后周，周世宗整军并向南北扩展。960年后周将领赵匡胤在陈桥兵变后即位，宋继承了后周的军政基础。", ChinaSources.n6),

    record("ten", 907, Economy, "10世纪前中期", "吴越经营钱塘，南唐立足江淮",
        "吴越以杭州为中心，重视堤塘、海贸和佛寺。吴为南唐所代后，金陵成为另一个宫廷与手工业中心。区域政权之间有战事，商业与工艺往来也持续发生。", ChinaSources.n6),
    record("ten", 975, Governance, "975—979年", "五代结束后，十国仍有自己的结局",
        "宋军于975年进入金陵，南唐覆亡；978年吴越纳土。979年北汉在太原降宋。中原王朝更替和各区域政权终结，因而需要分开标年。", ChinaSources.met6),

    record("liao", 916, Governance, "10世纪", "南北面官分别处理哪些事务",
        "辽廷用北面官管理部族、宫帐等事务，用南面官处理州县、赋税等事务。皇帝巡行与多座都城并用，反映季节迁徙和城市治理并存的格局。", ChinaSources.n7),
    record("liao", 1005, Economy, "1005年以后", "澶渊之盟后的边境市场",
        "宋辽结束一次大规模交战，约定岁币与边界秩序。此后双方使节往返，榷场内交易丝织品、牲畜等货物；相对稳定的边境同时保留了军事防务。", ChinaSources.n7),
    record("liao", 1125, Governance, "1125年以后", "辽亡与契丹人西迁",
        "金灭辽后，部分契丹人由耶律大石率领西行，在中亚建立西辽。原辽境内也有大量契丹人留居；迁徙者和留下者的经历，从此分属不同的政治空间。", ChinaSources.met7),

    record("song", 960, Governance, "10世纪后半叶", "宋初重新分配军权与财权",
        "宋廷逐步削弱藩镇世袭兵权，派文官知州，又把地方财赋的一部分集中到中央。新制度抑制军镇独立，同时让养兵与边防成为长期财政难题。", ChinaSources.n7),
    record("song", 1069, Economy, "1069年以后", "王安石变法为何引起争论",
        "新法试图通过青苗、募役和农田水利等办法改善信贷、役务与财政。中央的制度设计落到各县，会因执行方式与收成而产生不同后果，士大夫对此意见分歧。", ChinaSources.songreform),
    record("song", 1127, Governance, "1127年", "靖康之变与南方新朝廷",
        "金军攻破开封，宋徽宗、钦宗被俘。赵构在南方即位，随后朝廷辗转至临安；宋的宗室和部分官僚延续下来，政治中心和疆域发生改变。", ChinaSources.n7),

    record("xia-west", 1038, Ideas, "11世纪上半叶", "从创制西夏文到翻译佛典",
        "元昊时期推行西夏文字，用于官文书、法令与译经。黑水城等地留存的文书让研究者能从本地语言观察制度和信仰，补足邻国史籍的视角。", ChinaSources.xixia),
    record("xia-west", 1227, Society, "13世纪初至1227年", "王陵与西夏政权的终结",
        "蒙古军经过多次征战于1227年灭西夏。贺兰山东麓的陵园留下夯土建筑、碑刻与出土器物，可从葬制与建筑技术观察这个政权的社会组织。", ChinaSources.xixia),

    record("jin-jurchen", 1115, Governance, "1115—1127年", "女真建国与北方格局改组",
        "女真各部在完颜氏领导下反辽。金于1125年灭辽，继而南下攻宋。契丹贵族中另有人西迁建立西辽，故辽朝灭亡与契丹政治传统的终结不能划等号。", ChinaSources.n7),
    record("jin-jurchen", 1153, Society, "1153—1234年", "从中都到开封",
        "金迁都燕京，改称中都，华北行政与经济重心进一步北移。蒙古进攻后金廷又南迁开封，最终在蔡州灭亡。战乱与迁徙改变了沿途城市居民的生活。", ChinaSources.n7),

    record("southern-song", 1141, Governance, "12世纪中叶", "绍兴和议与宋金分界",
        "和议前后，宋金逐步确定以淮河一线等地为界。对沿边居民来说，边界的变化意味着户籍归属、税役与亲族往来都可能改变。", ChinaSources.n7),
    record("southern-song", 1180, Ideas, "12—13世纪", "书院、刻书与理学的传播",
        "朱熹等学者通过授课、书信和注经梳理经典，书院与坊刻把讲学内容带出单一师门。士人家庭可以购买相近的读本，科举阅读也逐渐受到这些解释的影响。", ChinaSources.songIdeas),
    record("southern-song", 1200, Economy, "12—13世纪", "泉州怎样维持远洋贸易",
        "码头、桥梁、窑址和多种宗教建筑把海港与内陆生产区连在一起。商人把瓷器等货物运往海外，市舶机构征税并管理船舶，港口收入成为国家财源之一。", ChinaSources.quanzhou),
    record("southern-song", 1276, Governance, "1276—1279年", "临安陷落后，宋廷仍在海上延续",
        "1276年元军进入临安，南宋部分臣民拥立宗室继续南下。1279年崖山海战后海上朝廷终结，因此临安陷落和南宋灭亡分属两个年份。", ChinaSources.n7),

    record("mongol", 1206, Governance, "1206—1234年", "从草原联盟到进入华北",
        "铁木真于1206年被推为成吉思汗。蒙古先后攻西夏和金，窝阔台时期灭金，如何从以骑兵动员为主转向征收农业区赋税成为新的统治问题。", ChinaSources.met7),
    record("mongol", 1260, Governance, "1260年起", "忽必烈与汗位之争",
        "蒙哥死后，忽必烈与阿里不哥争夺汗位。上都兼具草原驻夏营地与城市功能；随着帝国内部权力分化，忽必烈逐步建立以大都、上都为中心的朝廷。", ChinaSources.xanadu),

    record("yuan", 1271, Governance, "13世纪后半叶", "行省怎样联结中央与地方",
        "元廷在中书省直辖区域外设置行中书省，处理军政、财政与调度。驿站为持凭证的公使提供马匹和给养，维持长途交通，也给沿途民户带来供役负担。", ChinaSources.n7),
    record("yuan", 1290, Economy, "元代中后期", "江南粮食如何到达大都",
        "北方都城长期依赖江南财赋。海运从沿海北上，运河经过疏浚和改线后也能输粮；仓储、转运和水利工程共同决定都城能获得多少粮食。", ChinaSources.n7),
    record("yuan", 1300, Technology, "13—14世纪", "元代窑场怎样联通国内外买家",
        "景德镇等窑场在原料、釉彩与烧造工艺上持续试验，青花瓷逐渐成为重要产品。江河与海路把瓷器运往海外，器形和纹饰也留下与不同市场相互适应的痕迹。", ChinaSources.n7),
    record("yuan", 1351, Society, "1351—1368年", "河患、徭役与元末起事",
        "黄河水患与大规模治河征发加重民众负担，红巾军等力量相继起事。朱元璋在江南扩张，1368年建立明并攻入大都，元廷北迁。", ChinaSources.n8),

    record("ming", 1368, Governance, "洪武时期，1368—1398年", "里甲、黄册与县衙怎样联结",
        "朝廷按户口、田地登记人口与赋役，地方里甲承担征收和差役。1380年废中书省及丞相，中央六部直接向皇帝负责；中央集权与地方基层编制同时推进。", ChinaSources.n8),
    record("ming", 1405, Economy, "1405—1433年", "郑和船队与印度洋港口",
        "从永乐到宣德，朝廷多次派船队经东南亚驶向南亚和印度洋西岸。使节往来、朝贡交换和海图知识相互联系；官方航行结束后，民间商船仍在这些海域活动。", ChinaSources.n8),
    record("ming", 1421, Technology, "1421年迁都以后", "北京的宫城怎样获得粮食和物料",
        "北京成为都城，需要从南方长期输入粮食，也需要木材、砖瓦与工匠。运河沿线的船闸、仓储和漕运组织，使都城营造和江南生产发生持续联系。", ChinaSources.canal),
    record("ming", 1520, Society, "16世纪", "明代科举与地方士绅",
        "府州县学与分级考试把读书人纳入官府认可的资格体系。取得功名者既可能入仕，也可能在乡里主持修志、赈济和学校，家族资源影响读书与应试的机会。", ChinaSources.n8),
    record("ming", 1580, Society, "16世纪后期至17世纪初", "市镇、作坊与书坊扩展",
        "江南的棉纺织、丝织和出版将家庭劳动、作坊与商人联系起来。通俗小说、戏曲刻本和日用书籍面向更广的购买者；繁荣市镇也依赖粮食和原料的跨区流通。", ChinaSources.n8),
    record("ming", 1644, Governance, "17世纪前半叶至1644年", "明末财政与北京政局的终结",
        "辽东战争加重军饷需求，灾荒和加派税额进一步压迫部分农户。1644年李自成军进入北京，崇祯帝死；随后清军入关，南方仍有奉明宗室为帝的政权。", ChinaSources.n8),

    record("qing-early", 1616, Governance, "1616—1644年", "从后金、清国号到入关",
        "八旗把部分人口编入兼有军事与生活组织功能的单位。皇太极扩充蒙古、汉军旗制；1644年清廷迁都北京后，接收和改造原有州县体系，战争仍延续多年。", ChinaSources.n8),
    record("qing-early", 1681, Governance, "康熙时期", "平三藩与台湾设府",
        "平定三藩后，清廷得以重新安排南方军政。1683年清军进取澎湖，郑氏降清，次年设台湾府隶属福建；海峡航渡、贸易与移民此后又受不同政策调节。", ChinaSources.kangxi),
    record("qing-early", 1720, Governance, "18世纪前中叶", "从奏折到军机处",
        "皇帝通过奏折与部分官员直接通信，雍正时因处理军务设置军机机构。相较层层转递的常规公文，这种制度缩短了决策链条，也把重要政务集中到皇帝身边。", ChinaSources.n8),
    record("qing-early", 1750, Economy, "18世纪", "人口增长与跨区域粮食市场",
        "玉米、甘薯等作物进入部分山地，移民开垦改变了土地利用。稻米、棉布与茶叶经内河和沿海贸易流通；增产和贸易给地方带来机会，也伴随人地紧张与生态压力。", ChinaSources.n8),

    record("southern-ming", 1644, Governance, "1644—1662年", "从南京弘光到西南永历",
        "南明各朝廷面临清军推进、军镇各自为政和财源收缩。永历政权辗转西南，1662年永历帝遇害；大陆南明政权结束后，郑氏仍奉永历年号。", ChinaSources.nanming),
    record("southern-ming", 1662, Economy, "1662—1683年", "郑氏在台湾经营港口与屯垦",
        "郑成功迫使荷兰东印度公司交出热兰遮城。继承者以台湾西南为中心，通过海上贸易维持财政和军需，并以屯垦取得粮食；开发也改变了当地原住民的土地使用。", ChinaSources.zheng),

    record("qing", 1851, Society, "1851—1864年", "太平天国战争怎样改变长江流域",
        "太平军由广西北上，在南京建立政权。战争使多个省份人口大量死亡或流离，清廷借助地方团练和湘军、淮军征战，地方筹饷与带兵的权力随之增长。", ChinaSources.fuxing),
    record("qing", 1860, Technology, "19世纪60年代起", "洋务事业从军工扩展到运输通信",
        "江南制造总局、福州船政等机构引入机器、开设学堂与译书机构。轮船、铁路和电报又把生产与商贸连接起来；官办与官督商办各有资金和经营上的约束。", ChinaSources.fuxing),
    record("qing", 1895, Governance, "1895—1911年", "甲午战后从变法走向新政",
        "战败与《马关条约》加深财政和主权危机。1898年变法受挫后，清末新政仍推进新式学堂、新军和地方谘议局；1905年废科举，使既有士人入仕途径发生根本变化。", ChinaSources.fuxing),
    record("qing", 1901, Governance, "1901—1912年", "清末新政、预备立宪与帝制终结",
        "新式学校、军制与地方谘议局扩大了受教育者和地方精英的政治活动空间。铁路国有化激起保路运动，武昌起义后多省宣布独立；1912年清帝退位。", ChinaSources.fuxing),

    record("republic", 1912, Governance, "1912—1928年", "从临时政府到北洋政局",
        "南京临时政府成立后，袁世凯在北京就任临时大总统。议会与行政权冲突加剧，袁死后各军事集团分合；即使中央权威有限，地方教育、工业与城市公共事业仍在发展。", ChinaSources.modern),
    record("republic", 1919, Ideas, "1910年代至1920年代", "白话文、报刊与五四运动",
        "新文化运动借杂志和学校讨论语言、家庭伦理与科学。1919年围绕巴黎和会山东问题的抗议从学生扩展到工人、商人；报刊和社团把不同城市连入公共讨论。", ChinaSources.modern),
    record("republic", 1926, Governance, "1926—1936年", "北伐与南京国民政府",
        "北伐改变北洋各派的军政格局。南京国民政府建立后推进财政、交通和法制建设，但对各地控制程度不一，同时与共产党领导的根据地对抗。1931年九一八事变后东北遭日本占领。", ChinaSources.modern),
    record("republic", 1937, Society, "1937—1945年", "全面抗战中的平民、学校与工厂",
        "七七事变后战争扩大，日本侵略军在南京实施大屠杀。政府机关、学校和部分工厂向内地迁移；沦陷区、根据地和大后方的居民分别面对占领、轰炸、征用与物资短缺。", ChinaSources.fuxing),
    record("republic", 1946, Governance, "1945—1949年", "战后接收、内战与1949年的分界",
        "日本投降后，接收、复员与通货膨胀影响城市和乡村。国共谈判未能避免全面内战；1949年中华人民共和国成立，中华民国政府迁台。此后的两岸发展须区分各自的时间线。", ChinaSources.modern)
)

internal val chinaReadingsByEra = chinaRegionalReadings.groupBy {
    when (it.sortYear!!) {
        in Int.MIN_VALUE until -4000 -> 0
        in -4000 until -1000 -> 1
        in -1000 until 300 -> 2
        in 300 until 1000 -> 3
        in 1000 until 1450 -> 4
        in 1450 until 1770 -> 5
        in 1770 until 1900 -> 6
        in 1900 until 1945 -> 7
        else -> 8
    }
}
