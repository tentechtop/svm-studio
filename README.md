# SVM Studio

SVM Studio 是面向 `solana_golang` SVM 合约栈的本地开发工具集，目标是把合约从编写、Manifest 声明、字节码编译、字节码检查、部署签名到手机钱包扫码部署串成一条清晰、可验证、私钥不出端的工程链路。

它不是通用 Solidity IDE，也不是 EVM 工具链。它只聚焦当前 SVM 合约体系：

- `.svmasm`：SVM 汇编合约源码。
- `.soldy`：面向该 VM 的未来类 Solidity 语言，不等同于 EVM Solidity。
- `.svm.json`：合约 Manifest，声明计算上限、系统调用、升级权限等部署边界。
- `solana_golang/cmd/svmasm`：本地 SVM 编译器。
- `solana_golang/cmd/wallet`：本地钱包签名和合约部署命令。

## 核心能力

| 能力 | VSCode | GoLand / IDEA | 说明 |
| --- | --- | --- | --- |
| `.svmasm` 语法高亮 | 支持 | 支持 | 汇编源码可读性提升 |
| `.soldy` 语法高亮 | 支持 | 支持 | 为后续高级语言预留 |
| `.svm.json` Schema 校验 | 支持 | 依赖 IDE JSON 能力 | Manifest 字段边界前置检查 |
| 生成 Manifest | 支持 | 支持 | 扫描源码中的 `syscall` 并生成同名 Manifest |
| 编译合约 | 支持 | 支持 | 调用本地 `svmasm` 生成 `.svmbin` |
| 合约检查 | 支持 | 支持 | 编译到临时字节码，验证源码可编译 |
| 字节码检查 | 支持 | 支持 | 读取 SVM 字节码头、格式、hash、syscall 声明 |
| 本地 keystore 部署 | 支持 | 支持 | 调用本地钱包命令签名并提交 RPC |
| 手机钱包扫码部署 | 支持 | 支持 | IDE 临时托管字节码，手机钱包验 hash、签名、广播 |

## 架构视图

```mermaid
flowchart LR
    Developer["开发者"]
    Editor["SVM Studio<br/>VSCode / IDEA"]
    Source[".svmasm / .soldy<br/>.svm.json"]
    Compiler["solana_golang<br/>cmd/svmasm"]
    Bytecode["dist/*.svmbin"]
    LocalWallet["本地 wallet<br/>keystore 签名"]
    MobileServer["临时 LAN HTTP 服务<br/>10 分钟过期"]
    MobileWallet["手机钱包<br/>验 hash / 本地签名"]
    Rpc["SVM RPC"]

    Developer --> Editor
    Editor --> Source
    Editor --> Compiler
    Compiler --> Bytecode
    Bytecode --> LocalWallet
    LocalWallet --> Rpc
    Bytecode --> MobileServer
    MobileServer --> MobileWallet
    MobileWallet --> Rpc
```

## 目录结构

```text
svm-studio/
  common/                      共享 syscall 定义
  examples/                    最小合约示例
  idea/                        JetBrains IDEA / GoLand 插件
  scripts/                     本地测试与打包脚本
  vscode/                      VSCode 扩展
    schemas/                   Manifest JSON Schema
    src/                       扩展主逻辑
    syntaxes/                  TextMate 语法定义
```

## 环境要求

| 依赖 | 用途 | 建议 |
| --- | --- | --- |
| Windows PowerShell | 执行本地脚本 | PowerShell 5+ |
| Go | 运行 `solana_golang` 编译器和钱包命令 | 与链项目一致 |
| Node.js / npm | VSCode 扩展安装与打包 | Node 18+ |
| VSCode | VSCode 扩展开发与使用 | `^1.85.0` |
| JDK | IDEA 插件构建 | 17 |
| Gradle | IDEA 插件构建 | 优先使用本机 `gradle` 或缓存 wrapper |
| JetBrains IDE | IDEA 插件运行 | 2023.2 / build `232.*` |

先配置链项目路径。插件解析顺序为：编辑器配置 `svmStudio.chainRoot`、环境变量 `SVM_CHAIN_HOME`、默认路径 `F:\workSpace2029\solana_golang`。

```powershell
$env:SVM_CHAIN_HOME = "F:\workSpace2029\solana_golang"
```

链项目必须包含：

```text
cmd/svmasm/main.go
cmd/wallet/main.go
```

## 快速开始

```powershell
git clone https://github.com/tentechtop/svm-studio.git
cd svm-studio
$env:SVM_CHAIN_HOME = "F:\workSpace2029\solana_golang"
.\scripts\smoke-test.ps1
```

Smoke Test 会完成以下校验：

- VSCode 扩展 JavaScript 语法检查。
- QR SVG 渲染能力检查。
- `examples/hello.svm.json` JSON 校验。
- 调用 `solana_golang/cmd/svmasm` 编译 `examples/hello.svmasm`。
- 校验生成字节码的 `SVM1` 魔数和 Manifest 字节码格式。

## 安装 VSCode 扩展

开发调试：

```powershell
code F:\workSpace2029\svm-studio\vscode
```

在 VSCode 中按 `F5` 启动 Extension Development Host。

本地打包安装：

```powershell
cd F:\workSpace2029\svm-studio\vscode
npm install
npm run package
code --install-extension .\svm-studio-vscode-0.1.0.vsix
```

## 安装 GoLand / IDEA 插件

```powershell
cd F:\workSpace2029\svm-studio
powershell -ExecutionPolicy Bypass -File .\scripts\package-idea.ps1
```

构建产物：

```text
F:\workSpace2029\svm-studio\idea\build\distributions\svm-studio-idea-0.1.0.zip
```

安装路径：

```text
Settings -> Plugins -> Install Plugin from Disk
```

## 合约工程约定

推荐业务合约仓库使用下面的结构：

```text
your-contract-project/
  contracts/
    hello.svmasm
    hello.svm.json
  dist/
```

最小 `.svmasm` 示例：

```text
data message "hello from svm-studio"
syscall log message
exit
```

最小 `.svm.json` 示例：

```json
{
  "name": "hello_logger",
  "version": "0.1.0",
  "compute_unit_limit": 200000,
  "required_syscalls": ["log"],
  "upgrade_authority": "",
  "description": "Minimal SVM assembly contract that writes one log line."
}
```

Manifest 的关键边界：

- `name` 和 `version` 必填，不能为空。
- `compute_unit_limit` 范围是 `1` 到 `1400000`。
- `required_syscalls` 必须来自已声明 syscall 白名单，且不能重复。
- `upgrade_authority` 为空表示不声明升级权限。
- `additionalProperties` 为 `false`，禁止塞入未知字段。

## 编辑器命令

| 命令 | 使用对象 | 行为 |
| --- | --- | --- |
| `SVM: Build Contract` | `.svmasm` | 编译到 `dist/<name>.svmbin` |
| `SVM: Check Contract` | `.svmasm` | 编译到临时文件并立即清理 |
| `SVM: Generate Manifest` | `.svmasm` | 生成同名 `.svm.json` |
| `SVM: Inspect Bytecode` | `.svmbin` | 输出字节码格式、hash、syscall 等信息 |
| `SVM: Deploy Contract` | `.svmbin` | 使用本地 keystore 签名部署 |
| `SVM: Build & Deploy Contract` | `.svmasm` | 编译后直接本地 keystore 部署 |
| `SVM: Build & Mobile Wallet Deploy` | `.svmasm` | 编译后生成手机钱包扫码部署请求 |

编译底层调用：

```powershell
go run ./cmd/svmasm <input.svmasm> <output.svmbin>
```

当源码旁边存在同名 `<name>.svm.json` 时，编译器会把 Manifest 打入 `.svmbin`，形成带治理边界的正式部署字节码。

## 本地 keystore 部署

适合开发者自己掌握 payer 和 program keystore 的场景。

执行：

```text
SVM: Build & Deploy Contract
```

需要输入：

- `RPC URL`
- `Payer keystore path`
- `Program keystore path`
- `Extra deployment deposit lamports`

安全边界：

- 私钥文件只在本机钱包命令中读取。
- IDE 不保存私钥、不上传私钥、不托管 keystore。
- 提交到 RPC 的只有本地签名后的部署交易。

## 手机钱包扫码部署

适合把部署确认权交给手机钱包用户。IDE 只负责构建和临时托管部署材料，手机钱包负责校验、签名和广播。

执行：

```text
SVM: Build & Mobile Wallet Deploy
```

流程：

1. IDE 保存当前 `.svmasm`。
2. IDE 调用 `svmasm` 编译生成 `dist/<name>.svmbin`。
3. IDE 读取同名 Manifest，并计算 bytecode SHA-256。
4. IDE 在开发机局域网地址启动临时 HTTP 服务。
5. IDE 打开二维码页面。
6. 手机钱包扫码获取请求地址、bytecode hash 和过期时间。
7. 手机钱包拉取 bytecode 与 Manifest。
8. 手机钱包重新计算 bytecode hash 并与二维码内容比对。
9. 用户确认合约摘要、RPC、租金、押金和手续费。
10. 手机钱包本地签名并向公共 RPC 广播交易。
11. 手机钱包把 `signature` 和 `program_address` 回传给 IDE。
12. IDE 收到结果后关闭临时服务。

临时服务默认 10 分钟过期，请求过期或结果回调后都会关闭。

## 手机钱包请求协议

二维码载荷：

```json
{
  "type": "svm_deploy_request",
  "version": 1,
  "request_url": "http://<dev-machine-ip>:<port>/v1/deploy-requests/<id>",
  "bytecode_hash": "<sha256-hex>",
  "expires_at_unix_milli": 1760000000000
}
```

钱包拉取部署请求：

```text
GET /v1/deploy-requests/<id>
```

返回字段：

| 字段 | 说明 |
| --- | --- |
| `id` | 部署请求 ID |
| `type` | 固定为 `svm_deploy_request` |
| `version` | 协议版本 |
| `request_url` | 当前请求地址 |
| `result_url` | 钱包回传部署结果地址 |
| `rpc_url` | 用户确认后广播交易的 RPC |
| `chain_id` | 当前链标识 |
| `contract_name` | Manifest 合约名 |
| `bytecode_base64` | Base64 编码字节码 |
| `bytecode_hash` | SHA-256 hash |
| `bytecode_length` | 字节码长度 |
| `deposit_lamports` | 额外部署押金 |
| `expires_at_unix_milli` | 过期时间 |
| `manifest_json` | Manifest 原文 |

钱包回传结果：

```text
POST /v1/deploy-requests/<id>/result
```

成功结果：

```json
{
  "status": "submitted",
  "signature": "<tx-signature>",
  "program_address": "<program-address>",
  "wallet_address": "<wallet-address>",
  "submitted_at_unix_milli": 1760000001000
}
```

失败或拒绝时，钱包可以返回 `status`、`error` 或 `reason`，IDE 会展示原始结果摘要。

## 安全设计

- 私钥不出端：IDE 永远不接收手机钱包私钥、助记词或签名过程数据。
- Hash 必验：二维码中的 `bytecode_hash` 必须与钱包拉取到的字节码一致。
- 请求短期有效：部署请求默认 10 分钟过期，降低局域网暴露窗口。
- 临时服务无状态化：服务只服务当前部署请求，结果回调后主动关闭。
- 输入有边界：押金必须是非负整数，Manifest 由 JSON Schema 约束。
- 字节码可检查：部署前可通过 `Inspect Bytecode` 查看格式、hash、compute limit 和 syscall 声明。

## 打包脚本

VSCode：

```powershell
cd F:\workSpace2029\svm-studio\vscode
npm install
npm run package
```

GoLand / IDEA：

```powershell
cd F:\workSpace2029\svm-studio
powershell -ExecutionPolicy Bypass -File .\scripts\package-idea.ps1
```

Smoke Test：

```powershell
cd F:\workSpace2029\svm-studio
.\scripts\smoke-test.ps1
```

## 开发约束

- 保持工具链本地优先，不引入不必要的远程依赖。
- Manifest 字段必须显式声明，不做静默回退和隐藏补偿。
- 与部署相关的输入必须有边界检查。
- 错误信息必须能定位到编译器、钱包、Manifest、字节码或 RPC 环节。
- 生成产物放入 `dist/`、`build/` 或 `.vsix`，不提交到源码仓库。

## 当前定位

SVM Studio 的定位是一个工程化的合约开发入口，而不是链运行时本身。它把编辑器、编译器、Manifest、钱包和 RPC 串起来，同时把私钥、字节码 hash、请求过期和部署确认这些关键安全边界摆到用户面前。

