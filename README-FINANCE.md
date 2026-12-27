# JARVIS FINANCE — integração demonstrativa

Este projeto adiciona uma aba **Finance** ao JARVIS existente, mantendo a interface holográfica original.

## O que foi integrado
- Aba Finance acessível pelo botão `Finance` no painel HUD.
- Saldo simulado, entradas e saídas do mês.
- Análise de despesas por categoria.
- Extrato recente.
- Cadastro local de entradas e despesas fictícias.
- Relatório mensal demonstrativo.
- Comandos de voz: `abrir finance`, `quanto tenho`, `quanto gastei`, `mostrar extrato`, `relatório mensal`, `gastei 20` e `recebi 100`.
- Persistência local via `localStorage`.

## Importante
Esta versão **não se conecta ao Nubank nem ao Open Finance**. Todos os lançamentos são fictícios e identificados como `DEMO`. Não informe senhas, tokens ou dados bancários neste aplicativo.

## Build no GitHub Actions
1. Coloque `JarvisApp.zip` na raiz do repositório.
2. Salve o workflow fornecido como `.github/workflows/apk.yml`.
3. Execute o workflow manualmente em **Actions → APK → Run workflow**.
4. Baixe o artefato `jarvis-apk`.

O projeto usa Android Gradle Plugin 8.5.2, Kotlin 1.9.24, Java 17 e Gradle 8.9.
