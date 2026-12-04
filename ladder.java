///usr/bin/env jbang "$0" "$@" ; exit $?
// Runs Ladder straight from source with JBang: `jbang ladder.java`, or from anywhere with
// `jbang ladder@holly-cummins/ladder-tamboui-java`.
//JAVA 25+
//DEPS dev.tamboui:tamboui-tui:0.7.0
//RUNTIME_OPTIONS --enable-native-access=ALL-UNNAMED
//DEPS dev.tamboui:tamboui-panama-backend:0.7.0
// SOURCES and FILES are listed one by one: JBang cannot expand globs when run from a URL.
// Add new classes and levels here too.
//SOURCES src/main/java/dev/holly/ladder/AsciiTheme.java
//SOURCES src/main/java/dev/holly/ladder/AttractMode.java
//SOURCES src/main/java/dev/holly/ladder/Autopilot.java
//SOURCES src/main/java/dev/holly/ladder/Banner.java
//SOURCES src/main/java/dev/holly/ladder/Game.java
//SOURCES src/main/java/dev/holly/ladder/Level.java
//SOURCES src/main/java/dev/holly/ladder/Main.java
//SOURCES src/main/java/dev/holly/ladder/ModernTheme.java
//SOURCES src/main/java/dev/holly/ladder/Point.java
//SOURCES src/main/java/dev/holly/ladder/Renderer.java
//SOURCES src/main/java/dev/holly/ladder/Theme.java
//SOURCES src/main/java/dev/holly/ladder/Tile.java
//SOURCES src/main/java/dev/holly/ladder/World.java
//FILES levels/index.txt=src/main/resources/levels/index.txt
//FILES levels/01.txt=src/main/resources/levels/01.txt
//FILES levels/02.txt=src/main/resources/levels/02.txt
//FILES levels/03.txt=src/main/resources/levels/03.txt
//FILES levels/04.txt=src/main/resources/levels/04.txt
//FILES levels/05.txt=src/main/resources/levels/05.txt
//FILES levels/06.txt=src/main/resources/levels/06.txt
//FILES levels/07.txt=src/main/resources/levels/07.txt
//FILES levels/08.txt=src/main/resources/levels/08.txt
//FILES levels/09.txt=src/main/resources/levels/09.txt
//FILES levels/10.txt=src/main/resources/levels/10.txt
//MAIN dev.holly.ladder.Main
