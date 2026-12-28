<p align="center"><img src="docs/img/abertura.gif" width="640" alt="Arcos de luz se acendem, a lente com o nome TCL Glass nasce e a câmera mergulha nela até a tela inicial"></p>

# TCL Glass

Uma tela inicial de vidro para TVs TCL com Android TV, leve e sem propaganda, e um controle para celular Android que **liga a TV**.

**[Ver a página e experimentar](https://python00-glitch.github.io/tcl-glass/)** · **[Baixar o pacote](docs/apk/TclGlass.zip)** · **[Controle para o celular](docs/apk/TclGlassControle.apk)**

> Variante do [**Free My TV**](https://github.com/simbasjungles/free-my-tv), de simbasjungles (MIT). Vêm dele a conversa com a depuração da TV e a ordem segura para trocar a tela inicial. A interface, a abertura, os modos e o controle foram feitos aqui. Se a sua TV não for uma TCL como a descrita abaixo, comece por ele: funciona em muito mais marcas.

<table><tr><td width="68%"><img src="docs/img/tela.jpg" alt="Tela inicial com apps, filmes e ferramentas em vidro"><br><br><img src="docs/img/descanso.jpg" alt="Mar de pontos no descanso de tela"></td><td><img src="docs/img/controle.gif" alt="Controle no celular ligando a TV e digitando"></td></tr></table>


## Volume e menu rápido em vidro

O volume é uma pílula de vidro no alto da tela: uma conta com o número desliza por um fio de luz, grosso e aceso atrás dela, fino à frente. O botão de 3 listras abre outra pílula, embaixo, com som, ajustes de imagem da TV, timer, entradas, Wi-Fi, apps abertos, ajustes da TCL e desligar. Os dois aparecem por cima de qualquer app. Veja em [docs/video/paineis.mp4](docs/video/paineis.mp4).

Segurar Início por 3 segundos abre os **Recentes**: os últimos apps em cartões. OK traz a mesma tarefa de volta, do ponto em que estava, e a seta para cima fecha o app. Cada cartão mostra uma miniatura de onde você parou, quanto o app ocupa e se ele já foi fechado e por quê; embaixo, a RAM livre da TV. Veja em [docs/video/recentes.mp4](docs/video/recentes.mp4).

O volume e o botão de 3 listras são pegos na entrada do controle por um programa pequeno em C ([tv/native/controle.c](tv/native/controle.c)), antes do software da TCL. Se ele parar, o controle original volta na mesma hora.

O mar de pontos também vira o descanso de tela da TV inteira, no lugar das fotos do Google.

Os painéis usam um serviço de acessibilidade que recebe as teclas e, ao apertar Início, tira uma miniatura da tela. Ela fica só na memória da TV e pode ser desligada nos Ajustes. Para voltar aos painéis originais, vá em Ajustes, Volume e menu rápido.

## O que faz

- **Vidro que refrata**, desenhado em OpenGL ES 2, em quatro modos: OLED Black, White, Grey e Kids.
- **Abertura com música** de 2,7 segundos, sintetizada em [`musica/abertura.py`](musica/abertura.py).
- **Descanso**: depois de 3 minutos, só um mar de pontos, a 15 quadros por segundo.
- **Apps abertos**, com a memória de cada um e parada forçada.
- **Desligar de verdade**, apagar a tela ou reiniciar.
- **Motor de som**: vozes claras, cinema, noite, música, jogos.
- **Alexa**: impede o firmware de adormecer os apps dela e oferece um comando local, sem skill (experimental).
- **Controle no celular**: ligar, volume, navegação, OK e teclado com acentos.

## Instalar

1. **Na TV**: Configurações > Sistema > Sobre, OK sete vezes em *Versão do Android TV OS*. Depois, Opções do desenvolvedor > **Depuração USB**.
2. **No PC com Windows**: extraia [`TclGlass.zip`](docs/apk/TclGlass.zip), abra `instalar.bat`, digite o IP da TV e escolha **Permitir** nela.
3. **No celular Android**: instale o [controle](docs/apk/TclGlassControle.apk), toque na TV encontrada e escolha **Permitir** nela.
4. **Se quiser trocar a tela inicial**: Ajustes > *Usar como tela inicial*.

Para ligar a TV pelo celular ou pela Alexa, deixe **Espera em rede** e **Início rápido** ligados. Desligada totalmente, ela sai da rede e só o controle dela liga.

### Voltar atrás

Ajustes > **Voltar ao Google TV**. Se nada abrir, rode `voltar.bat` no PC. Nada é desinstalado: o app só desativa, e a volta religa tudo.

## Antes de usar

- Feito para a **TCL Smart TV Pro (Realtek RTD2880, Android 11)**. A troca foi testada em simulação com quedas de conexão em cada passo; em outros modelos, siga por sua conta e risco.
- A Depuração USB permite que aparelhos autorizados comandem a TV. Autorize só os seus e use apenas na rede de casa.
- Os apps são assinados com uma chave própria e não estão na Play Store.
- Filmes e séries precisam de uma chave gratuita do [TMDB](https://www.themoviedb.org/settings/api), que fica só na sua TV.

## Compilar

Sem Gradle: `javac` 8, `dalvik-exchange`, `aapt`, `zipalign`, `apksigner` e um `android.jar` (API 33).

```sh
export ANDROID_JAR=/caminho/android.jar KEYPASS=uma-senha
sh tv/build.sh          # tv/TclGlass.apk
KEYSTORE=../tv/chave.keystore sh controle/build.sh   # controle/Controle.apk
```

## Créditos

Free My TV (MIT), protocolo do [Fauxmo](https://github.com/n8henrie/fauxmo) (MIT), letra [Funnel Display](https://github.com/Dicotype/Funnel) (OFL), clima do Open-Meteo, filmes do TMDB e dados de onde assistir do JustWatch. Este produto usa a API do TMDB, mas não é endossado nem certificado pelo TMDB.

Projeto pessoal, sem ligação com a TCL. As marcas pertencem aos seus donos. Licença [MIT](LICENSE).
