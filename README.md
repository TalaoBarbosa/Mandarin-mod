# Mandarim Craft 说

Mod de Minecraft (Java 1.21.1, Fabric) para aprender chinês jogando: **quando um item novo entra no inventário, você tem alguns segundos para dizer o nome dele em mandarim, com os tons certos.** Acertou, fica com o item. Errou, perde, ouve a pronúncia e tenta de novo quando pegar outro.

- **Você vê o tom enquanto fala.** A pergunta é uma folha de caderno de caligrafia: o tom pedido é um traço vermelho claro, e a sua voz é a tinta que passa por cima dele na hora, subindo, reta ou caindo. No fim ela ganha a cor do resultado (verde = certo, amarelo = por pouco, vermelho = errado, com falhas no traço), a folha leva o carimbo do professor (对 certo, 再 de novo, 错 errado) e um bilhete embaixo diz o que fazer de diferente.
- **Não precisa calibrar nada.** O juiz dos tons aprendeu com 217 pessoas falando chinês. Vale a forma da linha em cada sílaba e a altura de uma sílaba em relação à outra. Falar grosso, fino, alto ou baixo não muda o resultado, nem variar a voz mais ou menos que os outros.
- **Funciona sem internet:** o reconhecimento de voz (Vosk, modelo chinês) roda no seu computador, e o áudio não sai dele.
- 115 palavras curtas do dia a dia (木头, 石头, 铁, 钻石, 面包, 剑…), não os nomes oficiais compridos (橡木原木), com pronúncia gravada por nativos.

## Instalar

1. Minecraft Java **1.21.1** com o **Fabric Loader** (instalador em [fabricmc.net](https://fabricmc.net/use/)). O Fabric API já vem dentro do mod.
2. Baixe o `mandarimcraft-….jar` na página [**Releases**](https://github.com/TalaoBarbosa/Mandarin-mod/releases/latest) e coloque na pasta `mods` (no Windows, `Win + R` e `%appdata%\.minecraft\mods`). Se tiver uma versão antiga do mod lá, apague.
3. Abra o jogo. Na primeira vez ele leva uns segundos preparando o reconhecimento de voz.
4. O Windows precisa deixar o jogo usar o microfone: Configurações → Privacidade → Microfone → "Permitir que aplicativos da área de trabalho acessem o microfone".

Funciona no Windows e no Linux. **No macOS ainda não:** a biblioteca de voz não carrega lá.

## Como jogar

Entre num mundo e clique em **[Ligar neste mundo]** no chat (ou `/mandarim comecar`). Para ver se o mod está ouvindo você, `/hanyu ajustes`.

**Palavra nova.** Ela aparece com 汉字 e pinyin com os tons, o mod toca a pronúncia e depois ouve você. Enquanto você não acertar, o pinyin continua lá, não importa quantas vezes errar.

**Quando erra.** Você tem mais uma chance na hora, com a dica do que faltou no tom. Se errar de novo, perde a pilha que estava em jogo (a folha mostra quantos itens são), e a palavra descansa alguns minutos antes de voltar. Uma vez por pergunta, não conta como erro: tom que ficou bem no limite, só metade da palavra, ou voz baixa demais para medir. Problema do mod ou do microfone nunca conta.

Pode pensar em voz alta: um "hm…" antes da palavra não atrapalha, nem uma pausa entre as sílabas. Percebeu que errou? Diga de novo na mesma hora: vale a vez que saiu certa. Só não adianta ir testando os tons em fila: de três vezes em diante, duas têm que sair certas. E se sair só um barulho ou um som curto, ele continua ouvindo até o tempo acabar. (Só cuidado quando a palavra tem uma sílaba: um "ah…" sozinho pode soar como outra delas, e aí conta.)

**O que não se perde.** O que estava com você (não em baús) ao ligar o mod, ao continuar depois de uma pausa ou ao sair do criativo. Também vira pergunta, mas errar a palavra nova não tira nada. Depois que você aprende a palavra, esses itens entram na revisão e no "quantos você tem?" como os outros: errou, perde ¼ da pilha. O que muda de nome (balde que você encheu, bife que assou) conta como item novo.

**Revisão.** Palavra aprendida volta quando você está com o item: depois de 10 min de jogo, 30 min, 2 h e 6 h, com menos dica (primeiro sem as marcas de tom, depois só o português). Com três revisões certas ela fica **dominada ★** (cada erro desconta uma). Errou: perde **¼ da pilha** (arredondado para cima) e a dica volta um passo. Item único, como ferramenta, não some: a palavra volta a ser nova.

**Quantos você tem?** A cada 20 minutos de jogo, sobre uma pilha de algo que você já aprendeu: diga o número com o classificador. 64 troncos: **六十四根木头** (liùshísì gēn mùtou); o nome no fim é opcional, e antes do classificador o 2 é 两 (两块石头). Errou: perde ¼ da pilha. Classificador trocado ganha uma dica e mais uma chance.

**Na hora certa.** Entre uma pergunta e outra há 30 s de sossego (mude com `/mandarim ritmo`), e ela espera você terminar o que está fazendo: não começa no meio de uma luta, caindo, na água, cavando ou longe do teclado. No alto da tela aparece o que ela está esperando.

**Treino, sem perder nada.** Tecla **H** abre o dicionário: clique para ouvir, botão direito para treinar a palavra. No treino dá para repetir quantas vezes quiser e ouvir a sua voz seguida da pronúncia certa. A tecla **J** toca de novo a última palavra pedida.

**Mouse em cima de um item** mostra o nome dele em chinês (menos o da pergunta que está aberta).

### Comandos do mundo
| comando | o que faz |
|---|---|
| `/mandarim comecar` · `pausar` · `continuar` | liga e desliga neste mundo |
| `/mandarim ritmo <5-600>` | segundos de sossego entre uma pergunta e outra (padrão 30) |
| `/mandarim palavras` · `faltam` | o que você já aprendeu e o que falta |
| `/mandarim trazer` | traz as palavras que você aprendeu em outros mundos, como revisão |
| `/mandarim esquecer <palavra\|tudo>` | a palavra volta a ser nova |

### Comandos do seu computador
Quase tudo está também em `/hanyu ajustes`, com o volume do microfone ao vivo.

| comando | o que faz |
|---|---|
| `/hanyu` | mostra a versão e os ajustes |
| `/hanyu ajustes` · `dicionario` | abre as telas |
| `/hanyu treinar [palavra]` | treina uma palavra, ou começa pelas que você mais erra |
| `/hanyu teste` | treino livre: diga qualquer uma das 115 palavras |
| `/hanyu ouvir <palavra>` | toca a pronúncia (vale 钻石, zuanshi ou diamante) |
| `/hanyu tons rigido\|normal\|leve` | quanto a voz pode fugir do tom (padrão rígido) |
| `/hanyu tempo <3-20>` | segundos para falar (padrão 7) |
| `/hanyu chances <0-2>` | chances extras quando erra (padrão 1) |
| `/hanyu dica auto\|pinyin\|hanzi\|nenhuma` | o que a pergunta mostra (padrão `auto`, como descrito acima) |
| `/hanyu linha sim\|nao` | a linha da voz enquanto fala (padrão sim) |
| `/hanyu escutar sim\|nao` | tocar a pronúncia antes da palavra nova (padrão sim) |
| `/hanyu nomes sim\|nao` | nome em chinês na dica dos itens (padrão sim) |
| `/hanyu gravar sim\|nao` | guardar o áudio das últimas 80 tentativas (padrão não) |

## Problemas comuns

- **O mod não me ouve.** Abra `/hanyu ajustes`, escolha o microfone e fale: a barra tem que mexer. Sem escolher, vale o microfone padrão do Windows (Configurações → Sistema → Som → Entrada), que pode não ser o do Discord.
- **Acerto as sílabas e erro o tom.** Olhe a sua linha em cima do desenho do tom. O erro mais comum de quem fala português é no 2º tom: falar mais alto não é 2º tom, a voz tem que **subir dentro da sílaba**, como em "é?". Se está frustrante, `/hanyu tons normal`.
- **Acho que o mod julgou errado.** Ligue `/hanyu gravar sim`: cada tentativa vira um `.wav` na pasta `mandarimcraft-gravacoes` do jogo, e o `logs/latest.log` guarda o que ele ouviu e as medidas de cada sílaba. Para mandar a pasta: `Win + R`, `%appdata%\.minecraft`, botão direito em `mandarimcraft-gravacoes` → **Compactar para arquivo ZIP**.

## Quão certo é o julgamento

O juiz dos tons aprendeu com umas 12.800 gravações de 217 pessoas, e foi medido só com gravações que ficaram de fora do aprendizado: na primeira linha, palavras novas de uma voz só; na segunda, pessoas novas:

| | passam, das ditas certo | são pegos, dos tons trocados |
|---|---|---|
| palavras ditas com calma, como no jogo (uma voz) | **96 de 100** | **91 de 100** |
| palavras de duas sílabas cortadas de frases corridas, de 216 pessoas | 90 de 100 | 80 de 100 |

Voz reta, sem tom nenhum, quase nunca passa. Os testes do projeto repetem uma parte dessa conta a cada mudança. Com quem está aprendendo, num microfone comum, deve ser um pouco menos.

## Montar

O GitHub Actions testa (Linux e Windows) e monta a cada envio, e publica em Releases o que entra no `main`. No seu computador, com Java 21: ponha o [`vosk-model-small-cn-0.22.zip`](https://alphacephei.com/vosk/models) em `src/main/resources/mandarimcraft/model.zip` e rode `./gradlew build` (no Windows, `gradlew.bat build`). Use o wrapper: com outra versão do Gradle o `.jar` pode sair vazio.

Os números do juiz dos tons (`tons.txt`) saem de `ferramentas/tons/treina.py`; o começo do arquivo explica como ele pensa. As figuras da folha da pergunta saem de `ferramentas/folha/figuras.py`, e um pacote de texturas pode trocá-las (`textures/gui/sprites/caderno`).

O que mudou em cada versão está no [CHANGELOG](CHANGELOG.md).

## Créditos e licenças

O código é MIT. Dentro do `.jar` vão também:

- **Pronúncias:** Audio-CMN (2015), CC BY-SA 4.0. Palavras: Yue Tan, Nicolas Vion, Hugo Pierre Lopez; sílabas: Chen Wang, Hugo Pierre Lopez. Foram editadas para o mod (cortadas, convertidas, com o volume igualado, e 47 palavras montadas a partir de pedaços) e continuam sob a mesma licença.
- **Juiz dos tons:** números medidos nas gravações do AISHELL-3 (Apache 2.0) e do Audio-CMN. As do AISHELL-3 não vão no `.jar`.
- **Modelo de voz e biblioteca:** Vosk, Apache 2.0.
- **Fonte chinesa:** recorte da LXGW WenKai GB, SIL Open Font License 1.1, renomeado para "Mandarim Kai" como a licença pede.
- **Fabric API**, Apache 2.0.

A ideia de esperar um momento calmo para perguntar veio do mod [Learn or Die](https://github.com/Larenlearn/learn-or-die).
