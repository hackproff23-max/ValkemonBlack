# Valkemon Black

Jogo Android no estilo dos RPGs de criaturas do GBA, com **câmera isométrica**.
Criado por **Fabricio R** com ajuda do Claude.

- **Pacote:** `org.valkemon.black`
- **Versão atual:** 0.6
- **Criaturas:** Valkemons
- **Item de captura:** Valkball

---

## 1. O que o jogo tem hoje

| Parte | O que faz |
|---|---|
| Tela inicial | Escolha do primeiro Valkemon: Ignivar (Fogo), Aquari (Água), Folhix (Planta) |
| Cidade Aurora | Mapa isométrico com Centro Valk, Loja Valk, casa, lago com píer, cercas, flores, placa e 3 NPCs |
| Centro Valk | Entrar pela porta cura todo o time |
| Loja Valk | Compra 5 Valkballs por $1000 |
| Rota 1 (norte) | Mato alto com encontros aleatórios (12% por passo) |
| Batalha | Lutar, Valkball, Time, Fugir · vantagem de tipo · XP · nível · dinheiro |
| Derrota | Volta ao Centro Valk e perde $500 |
| Menu | Valkédex, Valkemons, Mochila, Salvar, Fechar |
| Save | Automático ao sair do app e manual pelo menu |
| Personagem | Sprite próprio com respiração (parado) e caminhada nas 4 direções |
| Ícone | Arte própria do Valkemon Black |

### Tipos
Fogo > Planta > Água > Fogo. Normal é neutro. Golpe do mesmo tipo do Valkemon dá +50%.

### Valkemons (8)
| Nome | Tipo | Onde |
|---|---|---|
| Ignivar | Fogo | Inicial |
| Aquari | Água | Inicial |
| Folhix | Planta | Inicial |
| Pombix | Normal | Rota 1 |
| Roedin | Normal | Rota 1 |
| Larvo | Planta | Rota 1 |
| Peixor | Água | Rota 1 |
| Brasito | Fogo | Rota 1 |

### Controles
- **Direcional diagonal** (esquerda): cada seta anda numa diagonal da grade isométrica.
- **A**: falar / confirmar / avançar texto.
- **B**: voltar / avançar texto · **segurar B + direcional = correr**.
- **MENU**: abre o menu no mapa.

---

## 2. Estrutura dos arquivos

```
ValkemonBlack/
├── .github/workflows/build.yml   ← GitHub compila o APK sozinho a cada push
├── build.gradle                  ← versões do Android Gradle Plugin e Kotlin
├── settings.gradle
├── gradle.properties
└── app/
    ├── build.gradle              ← pacote, versão, assinatura
    ├── valkemon.jks              ← CHAVE DE ASSINATURA (não perder!)
    └── src/main/
        ├── AndroidManifest.xml   ← nome do app, ícone, tela deitada
        ├── res/
        │   ├── mipmap-*/ic_launcher.png   ← ícone em 5 tamanhos
        │   ├── drawable-nodpi/player.png  ← sprites do personagem (6x4)
        │   └── drawable-nodpi/ignivar.png ← sprites do Ignivar (6x4)
        └── java/org/valkemon/black/
            ├── MainActivity.kt   ← abre o jogo em tela cheia
            ├── GameView.kt       ← tudo do jogo: mapa, desenho, batalha, menus, save
            └── Data.kt           ← Valkemons, golpes, tipos, mapa e NPCs
```

### Onde mexer para…
- **Adicionar Valkemon ou golpe:** `Data.kt` → `Dex.especies`
- **Mudar o mapa:** `Data.kt` → `Mapa.linhas` (legenda no próprio arquivo)
- **Mudar falas dos NPCs:** `Data.kt` → `npcs`
- **Chance de encontro / preço da loja:** `GameView.kt` → `aoTerminarPasso()` / `loja()`
- **Nova versão:** `app/build.gradle` → aumentar `versionCode` e `versionName`

### Legenda do mapa
`.` grama · `,` pedra · `~` água · `T` árvore · `"` mato alto · `f` cerca · `D` píer · `*` flores ·
`C`/`c` centro/porta · `M`/`m` loja/porta · `H`/`h` casa/porta · `B` placa

---

## 3. Sprites

Folha do personagem: **6 colunas × 4 linhas**.

- **Linhas (direção):** 1 cima-direita (costas) · 2 baixo-direita (frente) · 3 baixo-esquerda (frente) · 4 cima-esquerda (costas)
- **Colunas:** 1–2 parado respirando · 3–6 caminhada
- **Fundo:** transparente de verdade ou magenta `#FF00FF`
- Mesmo tamanho e pés alinhados em todos os quadros.

Hoje o jogo usa a linha 2 para baixo-esquerda e espelha ela para baixo-direita.

---

## 4. Assinatura do APK

| Campo | Valor |
|---|---|
| Arquivo | `app/valkemon.jks` |
| Alias | `valkemon` |
| Senha | `valkemon123` |

- Sempre a mesma chave → atualizações instalam por cima.
- **Perdeu a chave = não dá mais para atualizar por cima.** Guarde uma cópia fora do celular.
- Deixe o repositório **privado** (a chave está dentro dele).

---

## 5. Termux — comandos explicados

### Preparar o Termux (só uma vez)
```bash
pkg update && pkg upgrade      # atualiza os pacotes do Termux
pkg install git unzip          # instala git (enviar ao GitHub) e unzip (abrir zip)
termux-setup-storage           # dá acesso à pasta Downloads do celular
git config --global user.name "Fabricio R"
git config --global user.email "seu-email@exemplo.com"
```
- `termux-setup-storage` cria `~/storage/downloads`, que é a pasta **Downloads** do celular.
- O nome/e-mail aparecem nos commits.

### Primeira vez (criar o repositório)
Antes, crie no site do GitHub um repositório **vazio e privado** chamado `ValkemonBlack`.
```bash
cd ~                                                  # vai para a pasta inicial
unzip -o storage/downloads/ValkemonBlack_vX.zip       # extrai o zip (-o = sobrescreve sem perguntar)
cd ValkemonBlack                                      # entra na pasta do projeto
git init                                              # transforma a pasta num repositório git
git add .                                             # marca todos os arquivos para enviar
git commit -m "Valkemon Black v0.1"                   # cria um "pacote" de mudanças com mensagem
git branch -M main                                    # chama o ramo principal de main
git remote add origin https://github.com/hackproff23-max/ValkemonBlack.git   # liga ao GitHub
git push -u origin main                               # envia para o GitHub
```
No `git push`, o GitHub pede usuário e **token** (não a senha).
Token: GitHub → Settings → Developer settings → Personal access tokens → gerar com permissão `repo` e `workflow`.

### Atualizar (toda nova versão)
```bash
cd ~
unzip -o storage/downloads/ValkemonBlack_vX.Y_DATA.zip   # extrai por cima da pasta antiga
cd ValkemonBlack
git add .                                                # pega o que mudou
git commit -m "vX.Y o que mudou"                         # descreve a mudança
git push                                                 # envia
```

### Comandos úteis
```bash
git status        # mostra o que mudou e ainda não foi enviado
git log --oneline # lista as versões enviadas
git pull          # baixa mudanças feitas direto no GitHub
ls                # lista arquivos da pasta
pwd               # mostra em qual pasta você está
cd ..             # volta uma pasta
```

### Erros comuns
| Erro | Solução |
|---|---|
| `rejected ... fetch first` | Rode `git pull --rebase` e depois `git push` |
| `Authentication failed` | Use o **token**, não a senha |
| `No such file` no unzip | Confira o nome do zip com `ls storage/downloads` |
| `not a git repository` | Você não está na pasta: `cd ~/ValkemonBlack` |

---

## 6. Baixar o APK

1. Depois do `git push`, abra o repositório no GitHub.
2. Aba **Actions** → clique na execução mais recente (bolinha verde = deu certo).
3. Em **Artifacts**, baixe **ValkemonBlack-apk** (vem num zip).
4. Extraia e instale o `.apk`.

Se a bolinha ficar vermelha, abra a execução, copie o erro e mande para o Claude corrigir.

---

## 7. Histórico

| Versão | O que mudou |
|---|---|
| 0.1 | Cidade isométrica, Rota 1, batalha, captura, menu, save |
| 0.2 | Sprite do personagem principal (respiração + caminhada) |
| 0.3 | Ícone novo, assinatura própria, APK release |
| 0.4 | Caminhada suave e contínua (sem travadas entre tiles) |
| 0.5 | Correr segurando B + direcional |
| 0.6 | Ignivar (inicial de fogo) com sprite; Valkemon da frente do time segue o jogador |

## 8. Próximas ideias
- Sprites dos NPCs e dos Valkemons (frente/costas para batalha)
- Interior dos prédios
- Treinadores, ginásio e insígnias
- Mais rotas, itens (poção) e música

## 9. Valkemon seguidor e sprites de Valkemons
- O **primeiro Valkemon vivo do time** anda atrás do jogador, um tile atrás, com a mesma animação.
- Valkemon com sprite usa a folha 6x4 (mesma grade do personagem), um pouco menor que o jogador.
- Na batalha: o seu usa a linha 1 (costas), o inimigo usa a linha 3 (frente).
- Valkemon sem sprite ainda aparece com o desenho feito por código.
- Para adicionar um sprite novo: coloque `nome.png` em `res/drawable-nodpi/` e registre em `spritesValk` no `GameView.kt` (`id da espécie to carregarBmp(R.drawable.nome)`).

## 10. Assets do personagem 00
Pasta `app/src/main/assets/personagem/00/` com cada ação recortada da folha completa (andar, correr, bike, pescar, surfar, voar, etc.). Lista e formato em `LEIAME.txt` dentro da pasta. Ainda **não** estão ligados ao jogo (o mapa continua usando `player.png` isométrico).
