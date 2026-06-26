# SVM Studio IDEA Plugin

This is the JetBrains IDEA adapter for the local `solana_golang` SVM contract toolchain.

## Local Build

```powershell
cd F:\workSpace2029\svm-studio\idea
gradle buildPlugin
```

Install the generated ZIP from:

```text
F:\workSpace2029\svm-studio\idea\build\distributions
```

This package targets JetBrains IDE build `232.*`, including GoLand `GO-232.8660.185`.

## Commands

The plugin adds a `Tools > SVM Studio` menu:

- `SVM: Build Contract`
- `SVM: Check Contract`
- `SVM: Generate Manifest`
- `SVM: Inspect Bytecode`
- `SVM: Deploy Contract`
- `SVM: Build & Deploy Contract`
- `SVM: Build & Mobile Wallet Deploy`

Set `SVM_CHAIN_HOME` when the chain repository is not at `F:\workSpace2029\solana_golang`.

`SVM: Build & Deploy Contract` is the default generic product flow: compile the active `.svmasm` with its same-name `.svm.json` manifest, output `dist/<name>.svmbin`, then deploy through the local wallet CLI.

`SVM: Deploy Contract` uses local keystore files for signing and submits only the signed transaction to the configured RPC URL. The plugin does not include POP/ERC20/NFT-specific deployment logic.

`SVM: Build & Mobile Wallet Deploy` builds bytecode, hosts a temporary LAN HTTP request, opens a QR page, and waits for the mobile wallet callback. The mobile wallet validates bytecode hash and manifest before signing; the IDE only provides bytecode and receives final status.
