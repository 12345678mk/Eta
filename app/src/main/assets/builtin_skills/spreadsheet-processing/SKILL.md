---
name: spreadsheet-processing
description: 表格清洗汇总：先勘察数据，脚本批处理，结果核对。
triggers: [表格, excel, csv, 汇总, 清洗, 去重, 合并, 透视, 公式]
anti-triggers: [写文案]
mode: hard
stage: once
---

# 表格处理

1. 勘察先行：行列数、类型、缺失、重复、异常值；有问题的先报告。
2. 明确产出：清洗/汇总/合并/转换，结果表长什么样、给谁用。
3. 脚本批处理（pandas），不手改上百行；合并先确认关联键唯一性。
4. 公式给可直接粘贴的：XLOOKUP/INDEX+MATCH、SUMIFS/COUNTIFS、TRIM/TEXTSPLIT。
5. 结果写新文件，绝不覆盖原文件。
6. 核对：前后行数变化、关键字段、汇总值能否对上原始数据。
