# 字体说明

- 文件：`NotoSansSC-Regular.ttf`（Noto Sans SC Regular，TrueType/variable font，约 17MB）
- 来源：https://github.com/google/fonts/tree/main/ofl/notosanssc
- 许可：SIL Open Font License 1.1（可自由商用、分发、嵌入文档；见同仓库 OFL.txt）
- 用途：`com.joel.iaimpbackend.support.PdfFontService` 以 `IDENTITY_H + EMBEDDED` 方式加载，
  用于服务端 PDF 报表（`support/PdfReportService`）的中文字体渲染与嵌入。
- 注意：OpenPDF（iText 2.x 分支）不支持 CFF 轮廓的 OTF 字体，替换字体时必须使用 TrueType（TTF）格式。
