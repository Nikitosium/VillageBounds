# Що змінилось у рефакторингу

## Видалено
- Балісту (не була зареєстрована): `BallistaBaseBlock`, `BallistaBaseBlockEntity`, `BallistaDynamicBakedModel`,
  `BallistaModelClient`, `initBallista`, блокстейт і моделі.
- Залишки старого мультиблока: блокстейти `siege_workbench_part_full/slab`, модель `siege_workbench_part`,
  дубль `siege_workbench.json` (= `siege_workbench_full.json`), папка `models/block/siege_workbench/`.
- `ModSiege` (влито в `ModBlocks` / `ModBlockEntities`), `ClientMethods` (замінено на `ClientHooks`).
- Мертвий код: `VillageGeometryUtil` 820 -> ~490 рядків (centroidX/Z, fitToNeighbours, overlapDepthXZ та ін.),
  `drawSimpleBox`, невикористані константи/приватні методи в рендері, порожня папка `client/mixin`.

## Нова структура пакетів
    hik1tka.vb
    ├─ VillageBounds            // тільки порядок ініціалізації
    ├─ registry/                // ModBlocks, ModBlockEntities, ModItems (+ ModRecipes, ModScreenHandlers окремо)
    ├─ network/                 // ModPackets, ServerNetworking
    ├─ platform/                // ClientHooks (міст спільний код -> клієнт, без reflection)
    ├─ village/                 // VillageData, VillageState, VillageSpawnRules, AnchorBlock
    ├─ geometry/                // VillageGeometryUtil, PolygonOps, TerritoryClipper
    ├─ siege/                   // WoodMaterial
    │  ├─ multiblock/           // MultiblockController, MultiblockPartBlock(+Entity)
    │  ├─ workbench/            // верстак, його частини, SiegeAssembly
    │  └─ drawing/              // SiegeDrawingItem, SiegeDrawingState, SiegeMachineType
    └─ client/
       ├─ VillageBoundsClient   // тільки реєстрація
       ├─ ClientVillage(s), ClientHooksImpl
       ├─ screen/ hud/ model/
       └─ render/               // TerritoryOverlay, RenderSetup, SpecialBlockRenderer,
                                // TerritoryRenderer, BufferZoneRenderer, WallRenderer

## siege_drawing
Предмет `villagebounds:siege_drawing`. Стан в NBT: `Machine` (ballista/catapult/battering_ram), `Material`
(id дощок, як у верстака), `Progress` (0..етапів).
- Shift + ПКМ: обрати наступну машину.  ПКМ по дошках: обрати матеріал.
- Після початку збірки (Progress > 0) тип і матеріал заблоковані.
- API для логіки збірки: `SiegeDrawingState.read(stack)`, `advance()`, `isComplete()`, `write(stack)`.
- Кількість етапів у `SiegeMachineType` тимчасова.

## Не чіпав
- `fabric.mod.json` (залежність `thief`, шаблонний опис).
- id `cooper_coin` (зміна зламає старі світи без alias).
- Логіку `ItemEntityMixin` та стан `breakingInCreative` у `SiegeWorkbenchBlock`.
- `VillageGeometryUtil` лише переміщено й почищено, злиття з PolygonOps/TerritoryClipper не робилось.

## Увага
Проєкт не збирався (в середовищі немає JDK-компілятора та Minecraft/Fabric залежностей).
Перевірено лише статичними скриптами: баланс дужок, шляхи пакетів, імпорти, звернення до видалених символів.
Перша збірка в тебе може підкинути дрібні помилки: пиши, виправлю.
