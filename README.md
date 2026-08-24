# Entrelinhas — tradutor contextual local

Aplicação full stack para tradução contextual e legendas quase em tempo real. Todo o processamento acontece no computador do usuário: não há API paga, upload de vídeo ou envio de áudio para terceiros.

## Recursos

- Tradução de texto com Ollama e `qwen2.5:7b`.
- Regras específicas para coreano: honoríficos, níveis de fala, sujeitos omitidos e contexto social.
- Contexto da cena e glossário de termos obrigatórios.
- Captura do áudio de uma aba, janela ou tela pelo navegador.
- Transcrição local com `whisper.cpp`.
- Legendas progressivas por WebSocket.
- Histórico das últimas falas usado para manter coerência.
- Interface responsiva e diagnóstico dos componentes locais.
- Nenhum vídeo ou áudio é armazenado; os segmentos temporários são removidos após a transcrição.

## Arquitetura

```text
Navegador
├── Tradutor de texto ───────────┐
└── Captura de áudio do sistema  │
        ↓ PCM 16 kHz / WebSocket │
Spring Boot                      │
├── whisper.cpp → transcrição    │
├── contexto das últimas falas   │
└── Ollama / Qwen 2.5 ←──────────┘
        ↓
Tradução e legenda no navegador
```

O frontend é servido pelo próprio Spring Boot. Isso elimina a necessidade de Node.js e permite iniciar o projeto com um único processo.

## Requisitos

- Windows 10 ou 11
- Java 17 ou superior
- Maven 3.8 ou superior
- Aproximadamente 6 GB livres para os programas e modelos
- Chrome, Edge ou outro navegador com compartilhamento de áudio compatível

O computador em que este projeto foi preparado possui i5-12400F, 16 GB de RAM e Radeon RX 7600. O modelo de tradução usa a GPU pelo Ollama; a configuração inicial do Whisper usa CPU para evitar competição pela memória da placa.

## Instalação local

Abra o PowerShell na pasta do projeto e execute:

```powershell
.\scripts\setup-local.ps1 -InstallOllama
```

O script:

1. Baixa o executável oficial do `whisper.cpp`.
2. Baixa o modelo multilíngue `Whisper Small`.
3. Instala o Ollama quando solicitado.
4. Baixa o modelo `qwen2.5:7b`.

Os downloads são feitos uma única vez. Os binários e modelos ficam em `tools/whisper/` e não são enviados ao Git.

Se o PowerShell bloquear scripts locais, execute apenas para esta janela:

```powershell
Set-ExecutionPolicy -Scope Process Bypass
.\scripts\setup-local.ps1 -InstallOllama
```

## Executar

```powershell
.\scripts\run.ps1
```

Depois, abra:

```text
http://localhost:8080
```

O terminal deve permanecer aberto enquanto a aplicação estiver em uso.

## Traduzir texto

1. Escolha os idiomas.
2. Digite ou cole o texto.
3. Acrescente contexto quando ele ajudar a identificar tom, relação ou sujeito.
4. Adicione termos ao glossário no formato `original=tradução`.
5. Clique em **Traduzir agora** ou pressione `Ctrl+Enter`.

Exemplo de contexto:

```text
Drama contemporâneo. Ji-eun fala formalmente com seu chefe Min-jun, mas está irritada.
```

Exemplo de glossário:

```text
민준=Min-jun
오빠=oppa
선생님=professor(a)
웹툰=webtoon
```

## Legenda ao vivo

1. Abra a aba **Legenda ao vivo**.
2. Confirme que Tradutor local e Reconhecimento de voz aparecem em verde.
3. Clique em **Compartilhar áudio**.
4. Escolha a aba, janela ou tela em que o vídeo está tocando.
5. Marque **Compartilhar áudio** na janela do navegador.
6. Reproduza o vídeo normalmente.

A aplicação detecta trechos de fala e espera uma pequena pausa antes de transcrever. O atraso esperado é de alguns segundos. Isso é intencional: em coreano, traduzir antes do fim da frase pode alterar completamente o sentido.

O suporte a áudio de janela/tela depende do navegador e do Windows. Compartilhar uma aba do navegador com áudio costuma ser a opção mais previsível.

## Configuração avançada

As opções podem ser alteradas por variáveis de ambiente:

```powershell
$env:OLLAMA_BASE_URL = 'http://localhost:11434'
$env:OLLAMA_MODEL = 'qwen2.5:7b'
$env:WHISPER_EXECUTABLE = 'C:\caminho\whisper-cli.exe'
$env:WHISPER_MODEL = 'C:\caminho\ggml-small.bin'
.\scripts\run.ps1
```

Para maior precisão, é possível trocar `ggml-small.bin` por `ggml-medium.bin`, com maior uso de memória e maior latência.

## Testes e build

```powershell
mvn test
mvn package
```

O pacote executável é gerado em `target/tradutor-local-2.0.0.jar`:

```powershell
java -jar target\tradutor-local-2.0.0.jar
```

## Privacidade

- Não existe chave de API.
- O navegador envia áudio somente para `localhost`.
- O backend cria arquivos WAV temporários para o `whisper.cpp` e os apaga logo após cada segmento.
- O texto é enviado somente ao Ollama em `localhost`.
- Não há banco de dados, telemetria ou histórico persistente.
