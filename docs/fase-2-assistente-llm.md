# Fase 2 — Assistente de voz com LLM (rascunho para revisão)

Status: **rascunho**. Nada de código começa antes do Diniz aprovar esta spec.
Escopo desta fase: trocar o parser por regra por um **cérebro tool-calling**, com
cascata de modelos para economia, aprendizado incremental e as primeiras tools
sobre os dados que o DeskHub já tem.

Fonte da visão de produto: ver memory `deskhub-product-vision` (Jarvis central da
casa, PT-BR, conta compartilhada, só contexto do comando vai pra LLM).

---

## 1. Objetivo

Hoje (Fase 1) o fluxo é `transcript -> RuleIntentParser -> VoiceIntent -> IntentExecutor -> fala`.
É determinístico, grátis e offline, mas o fraseado é fixo: qualquer frase fora dos
gatilhos cai em `Unknown`.

A Fase 2 mantém esse caminho barato como **primeira camada** e adiciona um cérebro
de LLM que entende linguagem natural livre, encadeia ações e compõe a resposta. O
que não muda: continua local-first, os repositories continuam sendo a única porta
pros dados, e nenhuma ação destrutiva acontece sem confirmação.

Critério de sucesso da fase (verificável): frases que hoje caem em `Unknown`
("remarca minha reunião de amanhã pras 4", "o que eu tenho essa semana e cria uma
tarefa pra ligar pro dentista sexta") passam a executar corretamente, e nenhuma
exclusão/edição acontece sem o usuário confirmar.

---

## 2. Princípio: tool-calling, não JSON parser descartável

A tentação é pedir pro LLM devolver um JSON tipo `{"intent":"create_task",...}` e
dar `parse` nisso. Isso é a mesma caixa da Fase 1 com um motor mais caro — e joga
fora quando as ações crescem (editar, excluir, encadear, Spotify, pesquisa).

O desenho é **tool-calling**: o DeskHub expõe um catálogo de ferramentas tipadas
(cada uma é uma operação sobre um repository), manda esse catálogo pro modelo, e o
modelo decide **quais** chamar, **com quais argumentos** e **em que ordem**. O
resultado de cada tool volta pro modelo, que pode chamar outra ou compor a fala
final. É um loop, não um parse.

Vantagem concreta: adicionar uma capacidade nova = registrar uma tool nova. Zero
mudança no orquestrador, no prompt base ou na UI.

---

## 3. Onde isso encaixa na arquitetura atual

### 3.1 A costura que a Fase 1 deixou pronta (e o que ela não cobre)

A interface `IntentParser` foi pensada pra ser trocada por LLM. Mas ela é
**one-shot**: `parse(transcript, now): VoiceIntent` — uma frase, uma intenção. Um
loop de tool-calling pode chamar 2–3 tools e compor a fala; não cabe num
`VoiceIntent` único. Então a Fase 2 **não** substitui `IntentParser`: adiciona um
seam novo acima dele.

### 3.2 Camadas (cascata)

```
VoiceAssistantViewModel.runCycle()
  |
  |-- Tier 0: RuleIntentParser (já existe, grátis, offline)
  |     frase conhecida? -> IntentExecutor -> fala   [fim]
  |     Unknown?         -> escala pro Tier 1
  |
  |-- Tier 1/2: AssistantBrain (novo) -- loop de tool-calling
  |     LlmClient.chat(system + histórico + catálogo de tools)
  |     while (resposta tem tool_calls):
  |         executa cada tool -> ToolResult -> devolve ao modelo
  |     resposta final (texto) -> fala
  |     registra no cache de aprendizado (ver §7)
```

O `VoiceAssistantViewModel` continua dono da máquina de estados
(`IDLE/LISTENING/THINKING/SPEAKING`) e do TTS. O `THINKING` agora cobre o loop de
tool-calling inteiro (pode durar 1–3 s com rede) — a animação de "pensando" já
existe e passa a ter razão de ser.

### 3.3 Componentes novos

| Componente | Responsabilidade | Espelha |
|---|---|---|
| `LlmClient` (interface) | 1 chamada chat-completions com tools; retorna texto ou `tool_calls` | `SpeechInput`/`SpeechOutput` (interface pura, impl Android/HTTP) |
| `OpenAiCompatLlmClient` | impl HTTP (Retrofit/OkHttp) do protocolo OpenAI `/chat/completions` | `SpotifyApi` + `SpotifyHttp` |
| `AssistantConfigStore` | guarda base URL + api key + model (BYOK), criptografado | `SpotifyTokenStore` (EncryptedSharedPreferences + Keystore) |
| `AssistantBrain` | o loop de tool-calling; monta prompt, despacha tools, compõe fala | — |
| `VoiceTool` (interface) + registry | catálogo tipado; cada tool declara nome, schema, se é destrutiva, e executa | `IntentExecutor` (reaproveitado por dentro) |
| `IntentCache` | cache normalizado transcript->ação pro loop de aprendizado (§7) | — |

`IntentExecutor` **não é jogado fora**: a lógica de criar evento/tarefa/nota e
consultar agenda/clima vira o corpo das tools correspondentes (ou as tools chamam
o executor). Zero reescrita da regra de negócio.

---

## 4. Camada de LLM: OpenAI-compatible + BYOK

### 4.1 Protocolo, não provider

O `LlmClient` fala o protocolo **OpenAI chat-completions** (padrão de fato:
OpenAI, Abacus RouteLLM, OpenRouter, Groq, Together, e qualquer gateway compatível
expõem o mesmo `/chat/completions` com `tools`/`tool_calls`). Trocar de provedor =
trocar base URL + key + nome do modelo. Nada no código amarra num provider.

### 4.2 BYOK (igual Spotify/Google)

A pessoa cadastra nas Settings:
- **Base URL** (ex.: `https://routellm.abacus.ai/v1` — a confirmar no onboarding do Abacus)
- **API key**
- **Modelo** (string livre; ex. um alias de roteamento do RouteLLM)

Guardado em `AssistantConfigStore` com EncryptedSharedPreferences (mesmo mecanismo
do `SpotifyTokenStore`). **A key nunca aparece em log, nem em crash, nem em
telemetria.** Presets prontos (Abacus, OpenAI, OpenRouter) só pré-preenchem base
URL + placeholder de modelo; a key é sempre da pessoa.

Amigos: cada um põe a própria key. O DeskHub não embute key de ninguém no build.

### 4.3 Sem key configurada

O cérebro Tier 1/2 fica desligado e a Fase 1 (Tier 0) segue funcionando igual. A UI
avisa "assistente avançado desativado — configure uma chave em Settings", do mesmo
jeito que o Spotify avisa quando falta `isConfigured`.

---

## 5. Cascata de modelos (economia)

Objetivo do Diniz: assinatura (custo mensal previsível) e não torrar token à toa.

| Tier | Quem | Custo | Faz |
|---|---|---|---|
| **0** | `RuleIntentParser` (local) | grátis | comandos frequentes e diretos ("que horas", "próximo evento", "cria tarefa X") |
| **1** | LLM barato/roteado (Abacus RouteLLM) | assinatura | linguagem natural livre, tool-calling, a maioria dos pedidos |
| **2** | modelo forte (via mesmo gateway) | assinatura | só quando o Tier 1 sinaliza que precisa (raciocínio mais pesado, pesquisa composta) |

**Decisão (Diniz, 2026-12-09): o roteamento fica no nosso código, não no gateway.**
Gateway "auto" (ex. RouteLLM decidindo a dificuldade por dentro) joga a escolha de
modelo pra fora do nosso controle — não dá pra ver, testar nem versionar, e o custo
por request vira opaco. Então a gente chama modelos **por nome explícito**, via o
mesmo gateway OpenAI-compat (um provider, uma key), e a regra de qual tier usar é
código nosso.

Importante separar duas coisas: a **ação** (criar/apagar) o modelo sempre propõe —
é da natureza do tool-calling, e é contida pelas tools determinísticas + o
`ConfirmDialog` (§8), não pelo roteamento. Já o **modelo que responde** é escolha
nossa. A lógica de negócio nunca fica na mão da IA, independente do tier.

**Tier 2 adiado.** Não se constrói a escalada pro modelo forte antes de ter caso
real em que o Tier 1 falha. A fatia 2 roda só Tier 0 + Tier 1. Quando aparecer o que
o Tier 1 não dá conta, a escalada entra como incremento, com a regra explícita no
app.

Hardware do tablet é irrelevante pros Tiers 1/2: rodam na nuvem. Opus via nuvem
funciona no Tab A7 Lite normalmente — a única coisa que o aparelho faz é STT, HTTP e
TTS. Modelo on-device fica fora de escopo (inviável nesse hardware).

---

## 6. Catálogo de tools — primeira fatia

Cada tool = nome, descrição (o modelo lê), schema de argumentos, flag `destructive`,
e o texto falado de retorno. Todas chamam repositories que **já existem**.

### 6.1 Agenda (`EventRepository`)
| Tool | Args | Destrutiva | Mapeia |
|---|---|---|---|
| `create_event` | `title, start, end?` (end default +1h) | não | `upsert` |
| `query_agenda` | `scope: now\|today\|week` | não | `observeUpcoming`/`observeInRange` |
| `update_event` | `event_id, title?, start?, end?` | **sim** | `upsert` (após achar) |
| `delete_event` | `event_id` | **sim** | `delete` / `deleteSeries` |

### 6.2 Tarefas (`TaskRepository`)
| Tool | Args | Destrutiva | Mapeia |
|---|---|---|---|
| `create_task` | `title, due_date?` | não | `upsert` |
| `query_tasks` | — | não | `observePending` |
| `complete_task` | `task_id` | não (reversível) | `setCompleted` |
| `delete_task` | `task_id` | **sim** | `delete` |

### 6.3 Notas (`NoteRepository`)
| Tool | Args | Destrutiva | Mapeia |
|---|---|---|---|
| `create_note` | `text` | não | `upsert` |
| `query_notes` | `date?` | não | `observeAll`/`observeForDate` |
| `delete_note` | `note_id` | **sim** | `delete` |

### 6.4 Clima (`WeatherRepository`)
| Tool | Args | Destrutiva | Mapeia |
|---|---|---|---|
| `query_weather` | `scope: now\|today` | não | `getWeather` |

### 6.5 Settings (`PreferencesRepository`)
| Tool | Args | Destrutiva | Observação |
|---|---|---|---|
| `set_preference` | `key, value` (lista fechada: tema, cidade do clima, antecedência do lembrete) | não | só chaves seguras; nada de desconectar conta por voz nesta fatia |

### 6.6 Como as tools acham o alvo (edição/exclusão)

`update_event`/`delete_task` precisam de um id. O usuário fala "cancela o dentista
de amanhã", não um id. Padrão: antes das tools de escrita por referência, o modelo
chama a tool de consulta (`query_agenda`/`query_tasks`), recebe itens **com id**, e
então chama a tool de escrita com o id certo. O loop de tool-calling já suporta isso
naturalmente. Se a consulta devolver mais de um candidato, o modelo **pergunta de
volta** ("tem dois amanhã, dentista ou academia?") em vez de chutar.

### 6.7 Fora desta fatia (fatias seguintes)
- **Spotify**: controle (play/pause/next/volume) já existe em `SpotifyRepository`,
  vira tool fácil. Mas **tocar por pedido** ("toca Pink Floyd") exige
  **search + play-by-URI**, que o repo **ainda não tem** — precisa de métodos novos
  (`search(query)`, `playUri(uri)`). Fatia própria.
- **Pesquisa web** ("qual o ator de tal filme?"): tool `web_search` que chama o
  tier com busca habilitada. Fatia própria.
- **Lembrete proativo 30min antes**: não é tool — é um `WorkManager` que observa a
  agenda e dispara TTS + card. Fatia própria (encosta no sync de Calendar que já
  existe).
- **Recall semântico** ("acha aquela nota sobre o encanador" sem id/título exato):
  tool `semantic_search` sobre uma camada de embedding dos notes/events. Entra na
  fatia de RAG + multi-turno (§11). As tools de consulta desta fatia (`query_*`) só
  fazem busca exata/por data; recall por significado é a adição.

---

## 7. Loop de aprendizado (Tier 1 alimenta Tier 0)

Pedido do Diniz: "seria bom até se a LLM Tier 1 alimentasse o Tier 0". Objetivo:
pedidos repetidos deixam de pagar LLM.

Ladder, do mais seguro pro mais ousado — só o primeiro degrau entra nesta fase:

1. **Cache de resolução (seguro, nesta fase).** Normaliza o transcript (minúsculas,
   sem acento, sem datas absolutas) e guarda em `IntentCache` o resultado que o
   Tier 1 produziu. Transcript idêntico/equivalente depois resolve local, sem
   chamar LLM. Datas relativas ("amanhã") são **recomputadas** na hora — o cache
   guarda a forma da ação, não a data resolvida.
2. **Cache por embedding (entra com a fatia de RAG, §11).** O degrau 1 casa string
   normalizada idêntica. Trocar o lookup por **similaridade de embedding** faz
   "marca dentista amanhã" acertar o cache de "agenda dentista pra amanhã" — muito
   mais hit. Reusa a mesma camada de embedding da tool de recall semântico (§6.7).
3. **Aprendizado de template (fase posterior, com portão).** Generalizar "cria
   tarefa X" num template com slot. Só promove um template depois de N confirmações
   batendo; qualquer divergência descarta.
4. **Ação destrutiva nunca é servida do cache sem confirmar.** Mesmo com cache hit,
   `delete_*`/`update_*` passam pelo `ConfirmDialog` (§8). O cache economiza a
   chamada de LLM, não o portão de segurança.

Nesta fatia implementamos só o degrau 1 (string normalizada). Degraus 2–4 ficam
anotados.

---

## 8. Segurança, privacidade e confirmação

- **Só contexto do comando vai pra LLM.** Nunca o banco inteiro. O modelo recebe o
  system prompt + a frase + os resultados das tools que **ele** pediu. Liberar o
  banco todo "por via das dúvidas" é permissão demais à toa (palavras do Diniz).
- **Dado pessoal fica no aparelho.** Título de evento/tarefa só sai se a tool da vez
  precisar. E-mail/conta do usuário nunca vão no payload.
- **Toda ação destrutiva por voz passa pelo `ConfirmDialog`** que já existe (Task 2).
  Fluxo: o modelo resolve a intenção -> em vez de executar, o DeskHub mostra o
  dialog "tem certeza?" com o alvo nomeado -> o usuário confirma na tela (ou por
  voz "sim", fatia posterior). Recorrente ganha a confirmação extra, igual à UI.
- **API key** criptografada, fora de log/crash/telemetria.
- **Sem speaker-id**: assistente é da conta, não de quem fala (decisão de produto).

---

## 9. Fluxo de uma volta (Tier 1)

1. `LISTENING`: STT devolve transcript (igual Fase 1).
2. Tier 0 tenta. Se reconhecer, executa e fala — fim (barato).
3. `THINKING`: `AssistantBrain` monta `system + transcript + tools` e chama `LlmClient`.
4. Modelo responde com `tool_calls`. Brain executa cada tool:
   - tool não-destrutiva: executa, devolve resultado ao modelo.
   - tool destrutiva: **não executa ainda** — levanta `ConfirmDialog`; só executa no confirm.
5. Loop até o modelo responder texto final.
6. Grava no `IntentCache` (§7, degrau 1).
7. `SPEAKING`: TTS fala a resposta final. `IDLE`.
8. Qualquer erro (rede/LLM/tool) → fala um fallback curto e volta pra `IDLE` (a regra
   atual de "nunca travar o botão" se mantém).

---

## 10. Decisões (resolvidas com o Diniz em 2026-12-09)

1. **Roteamento Tier 1/2: no nosso código, não no gateway.** Modelos chamados por
   nome explícito via gateway OpenAI-compat; a regra de qual tier é código nosso,
   testável e versionável. Nada de "auto" opaco. Tier 2 adiado até ter caso real de
   falha do Tier 1 (ver §5).
2. **Turno isolado na fatia 2; multi-turno + RAG juntos num incremento depois.**
   Multi-turno = histórico recente no prompt (não precisa de embedding). RAG =
   recall semântico sobre os dados (tool `semantic_search`, §6.7) + upgrade do cache
   de aprendizado pra casar por embedding (§7 degrau 2). Os dois entram na mesma
   fatia (§11). Embedding roda on-device (modelo pequeno) ou via endpoint do gateway
   — decido na implementação por custo/latência.
3. **Confirmação destrutiva: só `ConfirmDialog` visual nesta fase.** "Sim/não"
   falado entra depois, casado com a fatia de multi-turno (ambos precisam de uma 2ª
   rodada de escuta). Prioridade agora é valor prático.
4. **Base URL / modelo do Abacus**: só sai no onboarding quando o Diniz assinar
   (ainda não comprado). Até lá, desenvolvo contra qualquer gateway OpenAI-compat;
   trocar depois é só mudar os campos no BYOK.

---

## 11. Fatiamento proposto (cada fatia é PR fechado e testável)

1. **Infra de LLM**: `LlmClient` + `OpenAiCompatLlmClient` + `AssistantConfigStore` +
   tela BYOK em Settings. Verificação: configurar key e um "ping" de chat responde.
2. **Brain + tools não-destrutivas**: loop de tool-calling com create/query de
   agenda/task/note/clima. Cascata Tier 0→1 (sem Tier 2). Turno isolado.
   Verificação: frases livres de criação e consulta executam; `Unknown` da Fase 1 cai.
3. **Tools destrutivas + ConfirmDialog**: update/delete com portão visual.
   Verificação: "cancela o dentista de amanhã" mostra o dialog e só apaga no confirm.
4. **Cache de aprendizado (degrau 1, string normalizada)**: `IntentCache`.
   Verificação: repetir a mesma frase não chama a LLM de novo (logável em debug).
5. **Multi-turno + RAG/embedding**: histórico no prompt + tool `semantic_search` +
   cache por embedding (§7 degrau 2) + "sim/não" falado nas destrutivas.
   Verificação: "e amanhã?" encadeia; "acha a nota do encanador" recupera por
   significado.
6. **Incrementos soltos**: Spotify (search+play), web_search, lembrete proativo
   30min, Tier 2 (escalada), aprendizado de template — sem ordem fixa.

Fora de escopo da Fase 2: wake-word "Hey DeskHub", smart-home/Echo, multi-conta com
speaker-id — ficam pro roadmap pós-Fase 2 (memory `deskhub-product-vision`).

---

## 12. O que NÃO muda

- Local-first, Room, DataStore, MVVM + ServiceLocator.
- Repositories seguem sendo a única porta pros dados.
- Máquina de estados e animações do botão de voz (já entregues).
- Tier 0 continua offline e grátis; sem rede, o DeskHub ainda cria/consulta pelo
  parser de regra.
