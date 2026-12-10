# AVIATOR IA

Aplicativo Android com acesso à 836BET em WebView e analisador estatístico local do Aviator.

## Recursos iniciais
- WebView para https://www.836bet13.com/?id=290231265
- Cadastro manual de multiplicadores
- Histórico local (até 500 registros)
- Média e contagem de faixas nas últimas 100 rodadas
- Limpeza de histórico com confirmação

## Compilar
Requer JDK 17 e Gradle 8.9+:
```bash
gradle assembleDebug
```
O APK de depuração fica em `app/build/outputs/apk/debug/app-debug.apk`.

Também há workflow GitHub Actions que compila em cada push e publica o APK como artefato.

## Limites importantes
O app não prevê resultados nem garante ganhos. O registro de resultados é manual nesta primeira versão. Não há leitura de dados internos, automação de apostas ou interferência no site.
