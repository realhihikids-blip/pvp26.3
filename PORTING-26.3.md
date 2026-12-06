# Перенос на Fabric / Minecraft 26.3

Проект переписан с Yarn / 1.21.4 на **Minecraft 26.3** (Mojang-имена, Java 25, Loom 1.17, Fabric API 0.165.0+26.3, Gradle 9.6).

Сборка: `./gradlew build` (нужна JDK 25). Результат: `build/libs/pvpclient-2.0.0.jar`.

**Код ни разу не собирался и не запускался** (в среде переноса нет доступа к Maven Fabric/Mojang). Всё сделано по официальной документации Fabric 26.x и известным переименованиям. Если `gradlew build` выдаст ошибки — пришлите их, поправлю.

## Что изменилось
- Yarn → имена Mojang по всему коду (`Minecraft`, `LocalPlayer`, `Vec3`, `AABB`, `GuiGraphicsExtractor`, ...).
- GUI: `render` → `extractRenderState`, события ввода `KeyEvent` / `MouseButtonEvent` / `CharacterEvent`, `Matrix3x2fStack` вместо `MatrixStack`, `HudElementRegistry` вместо `HudRenderCallback`.
- GLFW больше нет (SDL): клавиши идут через `InputConstants` и `util/Keys.java`, мышь через `mouseHandler`.
- Мир: `util/WorldDraw.java` рисует боксы/линии через свой `RenderPipeline` + `LevelRendererMixin` (схема из документации Fabric 26.3). Всё рисуется сквозь стены.
- `Minecraft.screen` → `mc.gui.screen()`, `setScreen` → `mc.gui.setScreen(...)`.
- Классы энтити (кристалл, жемчуг, armor stand) определяются по id в реестре (`util/Ents.java`), эффекты тоже, чтобы не зависеть от переезда пакетов.
- Миксины: `required: false`, `defaultRequire: 0` — неподошедший хук пропускается с предупреждением в логе, а не роняет игру.

## Изменения поведения
- Логотип в ClickGUI/на титульном экране заменён текстом: `RenderPipelines.GUI_TEXTURED` в 26.3 удалён, замену проверить не удалось.
- Block Trail: режим «Block Model» рисуется как заливка.
- 3D Box в Player/Chest ESP и Block Trail рисуются без проверки глубины (видны сквозь стены).
- ESP/ProjectedInfo считают камеру по игроку (глаза + углы + FOV из настроек): в виде от третьего лица рамки могут слегка смещаться.
- Freecam: персонаж замораживается возвращением позиции в конце тика (раньше подменялся Input).
- Pearl-модули определяют владельца жемчуга как ближайшего игрока в момент появления.
- VanishDetector: id тотема исправлен на `totem_of_undying` (старый `totem_of_immortality` не существовал).

## Где вероятнее всего будут ошибки компиляции
1. `util/WorldDraw.java`, `mixin/LevelRendererMixin.java` — API `renderpearl` / `StagedVertexBuffer`.
2. `util/Keys.java` — `InputConstants.isKeyDown(Window, int)`.
3. Имена в `CameraMixin` (`setPosition` / `setRotation`) — если не совпадут, Freecam не заработает (в логе будет ошибка Mixin).
4. `Entity.fallDistance`, `Abilities.mayfly/flying`, `mc.gui.hud.isHidden()`.
