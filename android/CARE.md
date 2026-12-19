# 知爪安卓版 · 犬猫皮肤初筛与查证

本模块用于整理主诉、提示风险和辅助就医。分级与时限属于工程规则，尚未由执业兽医审核或完成临床验证。不能据此确诊、排除急症、开药或决定剂量。

## 本机初筛

`Triage.assess(species, text)` 只接收同一只宠物同一次咨询中的主人原话。物种使用 `cat`、`dog` 或 `unknown`。按时间从早到晚用换行符拼接，保留本轮早期危险信号。模型、资料、既往报告和助手提问不得拼入。结果的 `tags` 仅来自文字规则，采用固定英文键。

| 安卓 level | 提示 | 实现边界 |
| --- | --- | --- |
| 3 | 立即急诊 | 呼吸异常、面部肿胀、虚脱、抽搐、疑似误食或误用药物等触发。停止追问，当前会话不自动降级。 |
| 2 | 今天就诊或预约检查 | 破损、渗出、明显疼痛、快速扩散、食欲或精神异常等提示今天就诊。肿块、反复症状及追问后仍无法判断的情况提示预约。按返回的 `title` 和 `summary` 展示具体时机。 |
| 1 | 短期观察 | 仅限明确为猫犬、只有轻微起屑或泛红、新近发生、范围稳定、精神食欲正常、无瘙痒和用药疑问的情况。当天复查变化。 |
| 0 | 补充信息 | 尚需核实物种、症状、药物接触、病程等。不能解释成风险低。 |

优先显示急诊提示与就医入口，不等待图片、本地模型或外网检索。短回答依赖上一条追问，推荐用完整描述。方言、语音转写错误、否定范围、历史症状、多只宠物以及不在词表中的症状都可能造成误判。如与实际情况不符，以执业兽医的判断为准。

`Triage.photo` 只检查 ARGB 缩略图的亮度、对比细节和有效像素。深色被毛、反光和复杂背景都会影响判断。该步骤无法确认拍摄主体，也无法确定病因。图像模型输出由独立路径展示，需要主人核实。

## 手机直接联网检索

在用户同意后从后台线程调用 `Evidence.search(species, tags)`。查询仅采用固定物种和 11 类症状键，经白名单映射为英文检索词或预设科普页面。不会附加发言、照片、名字、坐标或设备标识。网络服务方仍能看到来源 IP、连接时间与所请求的主题。电脑服务和密钥均非必需。

- 康奈尔兽医学院来源须同时验证 HTTPS、响应类型、网页标题和正文关键字。中文短句为预先编写的主题简介，采用原文标题和链接，详情见[犬猫皮肤专科](https://www.vet.cornell.edu/hospitals/services/dermatology)、[猫皮肤病](https://www.vet.cornell.edu/departments-centers-and-institutes/cornell-feline-health-center/health-information/feline-health-topics/feline-skin-diseases)、[猫癣菌病](https://www.vet.cornell.edu/departments-centers-and-institutes/cornell-feline-health-center/health-information/feline-health-topics/ringworm-serious-readily-treatable-affliction)、[猫耳螨](https://www.vet.cornell.edu/departments-centers-and-institutes/cornell-feline-health-center/health-information/feline-health-topics/ear-mites-tiny-critters-can-pose-major-threat)、[犬耳痒](https://www.vet.cornell.edu/departments-centers-and-institutes/riney-canine-health-center/canine-health-information/itchy-ear-problems)、[犬湿性皮炎](https://www.vet.cornell.edu/departments-centers-and-institutes/riney-canine-health-center/canine-health-topics/hot-spots)和[犬特应性皮炎](https://www.vet.cornell.edu/departments-centers-and-institutes/riney-canine-health-center/canine-health-topics/atopic-dermatitis-atopy)。
- PubMed 通过 ESearch 与 ESummary 查询 2015 年以来的综述或指南。仅用返回的有效编号构造原文链接，核对标题中的动物及症状词，过滤撤稿标记。展示的类型来自收录元数据，未读取或评价全文。单进程请求按 [NCBI 公开接口频率说明](https://ncbiinsights.ncbi.nlm.nih.gov/2018/08/14/release-plan-for-e-utility-api-keys/) 留有余量，同一公网地址多人使用仍可能触发限流。
- 请求禁止重定向，单份响应最多 512 KiB，总等待预算 8.9 秒。两路独立请求，最多合计四条。任一路不可用时可展示另一来源的已核验条目。无匹配标签直接返回空数组，无法核实任何已请求来源时报告不可用。不同网络下访问结果可能不同。
- 结果仅供进一步阅读。相关文献不能证明宠物患有相应疾病，检索成功或失败也不会改变分级。

## 医疗安全参考

- 急症与尽快就诊的参考边界见康奈尔兽医学院的[急诊信号](https://www.vet.cornell.edu/hospitals/services/emergency-and-critical-care-0)、[紧急门诊](https://www.vet.cornell.edu/hospitals/services/urgent-care)和[猫呼吸困难](https://www.vet.cornell.edu/departments-centers-and-institutes/cornell-feline-health-center/health-information/feline-health-topics/dyspnea-difficulty-breathing)。
- 皮肤检查与局部护理参考 MSD 兽医手册的[小动物皮肤病诊断](https://www.msdvetmanual.com/integumentary-system/integumentary-system-introduction/diagnosis-of-skin-diseases-in-small-animals)、[犬外耳炎](https://www.msdvetmanual.com/dog-owners/ear-disorders-of-dogs/ear-infections-and-otitis-externa-in-dogs)、[犬皮肤肿块](https://www.msdvetmanual.com/dog-owners/skin-disorders-of-dogs/tumors-of-the-skin-in-dogs)，以及 [VCA 耳部护理注意事项](https://vcahospitals.com/resources/conditions-cat/eyes-ears-nose/top-tips-to-clean-your-pet-s-ears-with-confidence)和 [CDC 癣菌传播途径](https://www.cdc.gov/ringworm/causes/index.html)。
- 用药风险参考 [FDA 宠物止痛药安全说明](https://www.fda.gov/animal-veterinary/animal-health-literacy/get-facts-about-pain-relievers-pets)、[除蚤和驱蜱产品暴露风险](https://www.petpoisonhelpline.com/poison/flea-and-tick-medication/)和[美国兽医协会急救手册](https://ebusiness.avma.org/files/productdownloads/mcm-client-brochures-pet-first-aid-2025.pdf)。这些资料只用于风险教育，具体药品在中国大陆的适用性需经当地执业兽医核实。

## 验证记录

在工程根目录使用工作区 JDK 17 执行下列 PowerShell 命令。源码包独立使用时可将 `$bin` 改成已安装 JDK 的 bin 目录。

```powershell
$bin = '.\runtime\android-jdk\bin'
$out = Join-Path $env:TEMP 'dermai-triage-test'
New-Item -ItemType Directory -Force -Path $out | Out-Null
& "$bin\javac.exe" --release 8 -encoding UTF-8 -d $out android/app/src/main/java/cn/dermai/app/Triage.java android/tests/TriageTest.java
if ($LASTEXITCODE -ne 0) { throw '编译失败' }
& "$bin\java.exe" -cp $out TriageTest
```

- 合成样例回归通过 384 个断言，覆盖急症、中途升级、否定和假设、误用药物、观察条件、追问顺序与图像质量。每个场景可含多个断言，数量不代表病例数或医疗准确率。
- `Triage.java`、`Evidence.java` 使用 Android 35 平台库、build-tools 35.0.0 和 JDK 17 编译通过。另在桌面 JDK 21 使用相同的 Evidence 源码与临时测试依赖 org.json 20250517 进行了真实 HTTPS 请求。犬瘙痒、猫环形斑、犬耳部、猫瘙痒、猫耳部与寄生虫、犬渗出、物种未知的皮肤肿块分别得到 4、3、4、4、4、4、1 条已匹配来源，耗时约 0.61 至 3.00 秒。来源及数量随网络和索引变化。
- 桌面 Java 临时模拟连接测试覆盖未知词、非预设内容、重定向、声明长度越界、分段数据越界与慢响应。未知词未发请求，模拟的 10 次连接未携带测试标记或访问非目标地址，慢响应约 8.91 秒退出。这些是开发环境测试，不能替代安卓真机、地区网络和临床验证。
