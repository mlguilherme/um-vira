# Um! Vira

Jogo de cartas de dupla face para 2 a 6 jogadores (tu contra 1 a 5
adversários controlados pelo telemóvel/browser), inspirado na variante
«Flip» dos jogos de cartas de combinar cores. Cada carta física tem duas
faces: quando alguém joga uma carta **Vira**, o jogo inteiro passa para o
outro lado — montes, mãos e cores.

## ▶ Jogar no browser

**https://mlguilherme.github.io/um-vira/**

## Descarregar o APK (Android)

**[⬇️ Descarregar a última versão (um-vira.apk)](https://github.com/mlguilherme/um-vira/releases/latest/download/um-vira.apk)**

Também podes ver todas as versões na [página de releases](https://github.com/mlguilherme/um-vira/releases).

A versão web é um único ficheiro, [`index.html`](index.html), sem
dependências nem pedidos externos: HTML, CSS e JavaScript inline, cartas
desenhadas em CSS e sons gerados com WebAudio. Basta abrir o ficheiro (ou
o link acima) num browser moderno, no telemóvel ou no computador.
Definições e estatísticas ficam guardadas no `localStorage` do browser.

## Como se joga

- **Objetivo:** ser o primeiro a ficar sem cartas.
- **Baralho:** 112 cartas de dupla face. Começa no **Lado Claro**
  (moldura branca): vermelho, amarelo, verde e azul, números 1–9 sem
  zeros (72 números), por cor 2× +1, Inverter, Saltar e Vira, mais
  4 Muda de Cor e 4 Muda de Cor +2.
- **Lado Escuro** (moldura negra): rosa, turquesa, laranja e roxo,
  também 1–9 sem zeros, por cor 2× +5, Inverter, Saltar Todos e Vira,
  mais 4 Muda de Cor e 4 Muda de Cor e Compra — cartas mais pesadas.
- **Visibilidade, como no jogo físico:** vês o lado ativo das tuas cartas
  e o **outro lado** das cartas dos adversários, em miniatura junto a
  cada um. Toca num adversário para veres esse lado ampliado, com todas
  as cartas. Eles também veem o outro lado das tuas — pensa bem antes de
  virar, porque podes dar uma mão forte a quem está ao teu lado. Os bots
  e o botão de **Sugestão** usam apenas essa informação pública; a
  sugestão avisa quando virar daria uma mão forte a um adversário,
  nomeando as cartas que se veem.
- **Jogar:** carta da mesma cor, número ou símbolo. Sem carta jogável,
  compras 1 e podes jogá-la ou guardá-la (também podes comprar de
  propósito; nesse turno só jogas a carta comprada).
- **⟳ Vira:** só sobre a cor em jogo ou sobre outra Vira. Vira tudo:
  inverte a ordem dos montes de compra e de descarte (o novo topo é a
  carta que estava no fundo do descarte) e todas as mãos passam a jogar
  a outra face. Se o novo topo for Muda de Cor, quem jogou a Vira
  escolhe a cor.
- **Lado Claro:** +1 (compra 1 e perde a vez), Saltar, Inverter,
  Muda de Cor e Muda de Cor +2 — esta só é legal sem carta da cor em
  jogo e pode ser **desafiada**: se for ilegal, quem jogou compra 2; se
  for legal, o desafiante compra 4 e perde a vez.
- **Lado Escuro:** +5 (compra 5 e perde a vez), Saltar Todos (jogas
  outra vez), Inverter, Muda de Cor e Muda de Cor e Compra — escolhes a
  cor e o próximo compra até sair essa cor (as cartas compradas são
  reveladas). Desafio: se for ilegal, quem jogou sofre a compra; se for
  legal, o desafiante compra até à cor, mais 2 extra.
- Inverter a 2 jogadores funciona como Saltar.
- Ao ficares com 1 carta, toca em **UM!** Se te esqueceres e te
  apanharem, compras 2; se um adversário se esquecer, toca em
  **Apanhar!**
- **Pontos** pelo lado em que a ronda terminar: números = valor;
  +1 = 10; +5/Inverter/Saltar/Vira = 20; Saltar Todos = 30;
  Muda de Cor = 40; Muda de Cor +2 = 50; Muda de Cor e Compra = 60.
  Modos: **Ronda rápida** ou **Até 500** pontos.
- 1–5 adversários, dificuldade Fácil/Normal/Difícil, sons com
  interruptor, estatísticas guardadas e ecrã «Como jogar» incluído.
  Formas originais por cor: ● ▲ ■ ◆ no claro, ♥ ★ ✚ ☾ no escuro.

## Versão Android

O código Android completo (v1.2, sem permissões, Android 7.0+) está em
[`android/`](android/): Java puro desenhado em `Canvas`, motor de regras
testável na JVM (`Card`, `GameEngine`, `LayoutMath`) e testes em
`android/test/`.

### Compilar o APK

Pré-requisitos: JDK 17, Android SDK com *build-tools* 34.0.0 e
*platform* android-34, e Python 3 com Pillow (para gerar o ícone).

```bash
export JAVA_HOME=/caminho/para/o/jdk17
export ANDROID_HOME=/caminho/para/o/android-sdk
cd android
./build.sh
```

O script corre primeiro os testes do motor de regras na JVM (e falha se
algum falhar), gera o ícone, compila com `aapt2`/`d8` e assina com uma
chave de debug gerada localmente. O APK final fica em
`android/build/um-vira.apk`. Não é preciso Gradle nem Android Studio.

Os PNG do ícone (`res/mipmap-*/ic_launcher*.png`, `assets/`) e os
artefactos de compilação não estão versionados: são gerados pelo
`build.sh`/`make_icon.py`.

## Estrutura

```
index.html          versão web jogável (ficheiro único, GitHub Pages)
android/
  AndroidManifest.xml
  build.sh          compilação do APK sem Gradle
  make_icon.py      gera o ícone (metade clara / metade escura)
  src/              código Java da app
  test/             testes do motor de regras (JVM)
  res/              recursos (ícone adaptativo, cores)
```

## Nota

Jogo original, com nome, símbolos, formas e desenho próprios, apenas
inspirado na variante de dupla face dos jogos de cartas de combinar
cores. Não tem qualquer afiliação, patrocínio ou endosso da Mattel, Inc.
nem de qualquer outra empresa.

Todos os direitos reservados.
