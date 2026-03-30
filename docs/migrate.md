# Navigazione e migrazione dei dati

## Cos'è

La fase di migrazione dei dati è il processo che, data una `AdjacencyTable` già costruita e un ID seed, naviga il grafo delle dipendenze tra tabelle leggendo dal datasource `source` e scrivendo sul datasource `dest`.

I due datasource sono indipendenti dalla lingua dei nomi — la lingua è una proprietà dello schema (nomi di tabelle e campi), non del datasource. Sorgente e destinazione possono usare la stessa lingua oppure lingue diverse: questo è gestito dal livello di traduzione, non dalla navigazione.

La navigazione è una DFS ricorsiva guidata dalla `AdjacencyTable`. Per ogni istanza seed viene creato un `RowContext` che traccia lo stato della visita — le righe già visitate, l'ordine di inserimento e la mappa degli ID sorgente→destinazione. Al termine della DFS, il `MigrationWriter` scrive le righe nell'ordine corretto.

---

## Componenti

### `RowContext`

Contiene tutto lo stato relativo alla migrazione di una singola istanza seed. Una nuova istanza viene creata per ogni seed migrato — non è condivisa tra migrazioni diverse.

```
visited:        Map<TableKey, SourceRow>   -- righe già visitate
idMaps:         Map<TableKey, Long>        -- srcId → dstId per ogni riga inserita
insertionOrder: List<TableKey>             -- ordine post-order della DFS
```

**`TableKey`** è una chiave composta `"NOMETABELLA::id"` (sempre uppercase) che identifica univocamente una riga nel contesto della migrazione corrente. Evita collisioni tra righe di tabelle diverse che potrebbero avere lo stesso ID numerico.

```
TableKey("SOGGETTO", 1)      → "SOGGETTO::1"
TableKey("VERSIONE", 1)      → "VERSIONE::1"
```

Le operazioni principali:

```
isVisited(key):              boolean  -- controlla se la riga è già stata visitata
put(key, row):               void     -- registra la riga come visitata
insertionOrder.add(key):     void     -- aggiunge in post-order
registerIdMapping(key, dstId): void   -- registra l'ID generato dopo l'INSERT
resolveId(key):              Long     -- recupera il dstId dato il srcKey
```

### `SourceRow`

Rappresenta una riga letta dal datasource sorgente.

```
id:     Long
fields: Map<String, Object>
```

### `MigrationVisitor`

Esegue la DFS. Legge dal datasource `source` e popola il `RowContext`. Non scrive nulla sul datasource `dest` — la lettura e la scrittura sono fasi separate.

```
adjacencyTable: AdjacencyTable
source:         DataSource
```

### `MigrationWriter`

Legge il `RowContext` popolato dal visitor e scrive le righe sul datasource `dest` nell'ordine stabilito da `insertionOrder`. Prima di costruire ogni INSERT traduce il nome della tabella e dei campi tramite `TranslationMap`, risolve le FK tramite `idMaps` e delega la conversione dei valori ai `FieldTypeHandler` registrati.

```
dest:           DataSource
translationMap: TranslationMap
typeHandlers:   List<FieldTypeHandler>
```

### `TranslationMap`

Fornisce la traduzione bidirezionale dei nomi di tabelle e campi tra le due lingue. Se una traduzione non è presente restituisce il nome originale invariato (passthrough).

```java
public interface TranslationMap {
    String resolveTable(String sourceTable);   // "SOGGETTO" → "SUBJECT"
    String resolveField(String sourceTable,
                        String sourceField);   // "SOGGETTO.NOME" → "NAME"
}
```

La `TranslationMap` viene caricata da una sorgente esterna (tabella DB, file, ecc.) tramite un `TranslationProvider` configurato a monte — il `MigrationWriter` la riceve già pronta e la usa in sola lettura.

### `FieldTypeHandler`

Interfaccia che astrae la conversione di un valore dal tipo sorgente al tipo destinazione. Il `MigrationWriter` interroga la lista di handler registrati in ordine e usa il primo che dichiara di saper gestire quel valore e tipo SQL.

```java
public interface FieldTypeHandler {
    boolean canHandle(Object value, int targetSqlType);
    void setParameter(PreparedStatement ps, int index,
                      Object value, int targetSqlType) throws SQLException;
}
```

Le implementazioni concrete previste:

- **`DateFieldTypeHandler`** — gestisce `java.sql.Date` e conversioni da `java.util.Date`
- **`TimestampFieldTypeHandler`** — gestisce `java.sql.Timestamp`, incluse conversioni di timezone
- **`ClobFieldTypeHandler`** — materializza il `Clob` sorgente come `String` durante la lettura in `fetchRow`; in scrittura usa `setClob` o `setString` a seconda del DB destinatario
- **`DefaultFieldTypeHandler`** — fallback generico, delega a `setObject` per tutti i tipi non gestiti dagli handler precedenti; deve essere sempre l'ultimo della lista

### `MigrationEngine`

Orchestra le due fasi. Crea il `RowContext`, invoca il visitor, poi il writer.

```
seedTable: String
visitor:   MigrationVisitor
writer:    MigrationWriter
```

---

## Navigazione — DFS ricorsiva

### Algoritmo

```
visit(key, ctx):
  se ctx.isVisited(key) → return          -- caso base: già visitata

  row = fetchRow(key.table, key.id)       -- leggi dal DB sorgente
  ctx.put(key, row)

  entry = adjacencyTable.get(key.table)

  per ogni FK in entry.fkRelations:
    fkId = row.get(fk.joinField)          -- l'ID è nella riga corrente
    visit(TableKey(fk.relatedTable, fkId), ctx)

  per ogni REFERENCE in entry.referenceRelations:
    children = fetchChildren(             -- cerca le righe figlie nel DB
      ref.relatedTable,
      ref.joinField,
      key.id)
    per ogni child:
      visit(TableKey(ref.relatedTable, child.id), ctx)

  ctx.insertionOrder.add(key)             -- post-order: tutti i figli prima
```

### Perché post-order

L'ordine post-order garantisce che quando si inserisce una riga, tutte le righe da cui dipende tramite FK siano già state inserite e i loro `dstId` già registrati in `idMaps`. Le foglie del grafo vengono sempre inserite per prime.

Esempio con il DDL di riferimento, seed `SOGGETTO::1`:

```
visit(SOGGETTO::1)
  visit(VERSIONE::3)          ← FK ULTIMAVERSIONE
    visit(DATIVARIABILI::7)   ← FK IDDATIVARIABILI
    insertionOrder.add(DATIVARIABILI::7)
    visit(SOGGETTO::1)        ← FK IDSOGGETTO → già visitata, skip
    insertionOrder.add(VERSIONE::3)
  visit(DATIVARIABILI::7)     ← FK ULTIMIDATIVARIABILI → già visitata, skip
  visit(VERSIONE::3)          ← REFERENCE IDSOGGETTO → già visitata, skip
  insertionOrder.add(SOGGETTO::1)

insertionOrder finale:
  [DATIVARIABILI::7, VERSIONE::3, SOGGETTO::1]
```

Il ciclo `SOGGETTO ↔ VERSIONE` viene risolto implicitamente dal visited set — non serve nessuna logica speciale.

### Lettura dal datasource sorgente

**`fetchRow`** — recupera una singola riga per chiave primaria:

```java
SourceRow fetchRow(String table, Long id) {
    return jdbc.queryForObject(
        "SELECT * FROM " + table + " WHERE " + pkField(table) + " = ?",
        rowMapper, id
    );
}
```

**`fetchChildren`** — recupera le righe figlie per una reference entrante:

```java
List<SourceRow> fetchChildren(String table, String joinField, Long parentId) {
    return jdbc.query(
        "SELECT * FROM " + table + " WHERE " + joinField + " = ?",
        rowMapper, parentId
    );
}
```

La differenza strutturale tra le due query riflette la distinzione tra FK e REFERENCE nella `AdjacencyTable`:

- **FK** → `WHERE pk = ?` — al più una riga
- **REFERENCE** → `WHERE joinField = ?` — zero o N righe

---

## Scrittura — inserimento in post-order

Terminata la DFS, `MigrationWriter` scorre `insertionOrder` e inserisce ogni riga sul datasource destinazione.

### Risoluzione delle FK

Prima di costruire l'INSERT, per ogni campo che è una FK il writer deve tradurre il valore sorgente (`srcId`) nel corrispondente valore destinazione (`dstId`). Questo è possibile perché le righe referenziate sono già state inserite in precedenza — l'ordine post-order lo garantisce.

```java
for (TableKey key : ctx.insertionOrder()) {
    SourceRow row = ctx.get(key);
    String destTable = translationMap.resolveTable(key.table());

    Map<String, Object> destFields = new LinkedHashMap<>();
    for (String field : row.fields().keySet()) {
        Object value = row.get(field);

        if (isFkField(key.table(), field)) {
            // traduce srcId → dstId tramite idMaps
            TableKey fkKey = TableKey.of(referencedTable(key.table(), field), (Long) value);
            value = ctx.resolveId(fkKey);
        }

        // traduce il nome del campo da lang1 a lang2
        String destField = translationMap.resolveField(key.table(), field);
        destFields.put(destField, value);
    }

    Long dstId = insertRow(destTable, destFields);
    ctx.registerIdMapping(key, dstId);
}
```

### Inserimento con type handling

Prima di eseguire l'INSERT, il writer costruisce i parametri del `PreparedStatement` delegando ogni valore al primo `FieldTypeHandler` che dichiara di saperlo gestire:

```java
Long insertRow(String table, Map<String, Object> fields) {
    String sql = buildInsert(table, fields);
    KeyHolder keyHolder = new GeneratedKeyHolder();
    jdbc.update(con -> {
        PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
        int i = 1;
        for (Map.Entry<String, Object> entry : fields.entrySet()) {
            Object value = entry.getValue();
            int sqlType = resolveSqlType(table, entry.getKey());
            FieldTypeHandler handler = typeHandlers.stream()
                .filter(h -> h.canHandle(value, sqlType))
                .findFirst()
                .orElseThrow();
            handler.setParameter(ps, i++, value, sqlType);
        }
        return ps;
    }, keyHolder);
    return keyHolder.getKey().longValue();
}
```

Il `DefaultFieldTypeHandler` in coda alla lista garantisce che ci sia sempre un handler che matcha — `canHandle` restituisce sempre `true` e delega a `setObject`.

---

## Orchestrazione

```java
public void migrate(Long seedId) {
    RowContext ctx = new RowContext();
    visitor.visit(TableKey.of(seedTable, seedId), ctx);
    writer.write(ctx);
}
```

Le due fasi sono nettamente separate:

- **visita** — legge tutto dal sorgente, costruisce il grafo in memoria
- **scrittura** — inserisce sul destinatario nell'ordine corretto

Questa separazione permette di ispezionare il `RowContext` tra le due fasi — utile per logging, dry-run o validazione prima di toccare il DB destinazione.

---

## Class diagram

```plantuml
@startuml

skinparam classAttributeIconSize 0
skinparam defaultFontName monospaced
skinparam classBorderThickness 1
skinparam ArrowThickness 1

class TableKey {
  + table: String
  + id: Long
  + of(table: String, id: Long): TableKey
  + toString(): String
}

note right of TableKey
  formato: "NOMETABELLA::id"
  sempre uppercase
end note

class SourceRow {
  + id: Long
  + fields: Map<String, Object>
  + getId(): Long
  + get(field: String): Object
}

class RowContext {
  - visited: Map<TableKey, SourceRow>
  - idMaps: Map<TableKey, Long>
  - insertionOrder: List<TableKey>
  + isVisited(key: TableKey): boolean
  + put(key: TableKey, row: SourceRow): void
  + get(key: TableKey): SourceRow
  + registerIdMapping(key: TableKey, dstId: Long): void
  + resolveId(key: TableKey): Long
  + insertionOrder(): List<TableKey>
}

RowContext ..> TableKey : usa come chiave
RowContext ..> SourceRow : contiene

class MigrationVisitor {
  - adjacencyTable: AdjacencyTable
  - source: DataSource
  + visit(key: TableKey, ctx: RowContext): void
  - fetchRow(table: String, id: Long): SourceRow
  - fetchChildren(table: String,
      joinField: String,
      parentId: Long): List<SourceRow>
}

MigrationVisitor ..> RowContext : popola
MigrationVisitor ..> AdjacencyTable : consulta
MigrationVisitor ..> SourceRow : produce

interface FieldTypeHandler {
  + canHandle(value: Object,
      targetSqlType: int): boolean
  + setParameter(ps: PreparedStatement,
      index: int,
      value: Object,
      targetSqlType: int): void
}

class DateFieldTypeHandler {
  + canHandle(value: Object,
      targetSqlType: int): boolean
  + setParameter(ps: PreparedStatement,
      index: int, value: Object,
      targetSqlType: int): void
}

class TimestampFieldTypeHandler {
  + canHandle(value: Object,
      targetSqlType: int): boolean
  + setParameter(ps: PreparedStatement,
      index: int, value: Object,
      targetSqlType: int): void
}

class ClobFieldTypeHandler {
  + canHandle(value: Object,
      targetSqlType: int): boolean
  + setParameter(ps: PreparedStatement,
      index: int, value: Object,
      targetSqlType: int): void
}

note right of ClobFieldTypeHandler
  lettura: Clob materializzato
  come String in fetchRow
  scrittura: setClob o setString
  a seconda del DB dest
end note

class DefaultFieldTypeHandler {
  + canHandle(value: Object,
      targetSqlType: int): boolean
  + setParameter(ps: PreparedStatement,
      index: int, value: Object,
      targetSqlType: int): void
}

note right of DefaultFieldTypeHandler
  fallback: canHandle sempre true
  delega a setObject
  deve essere ultimo in lista
end note

FieldTypeHandler <|.. DateFieldTypeHandler
FieldTypeHandler <|.. TimestampFieldTypeHandler
FieldTypeHandler <|.. ClobFieldTypeHandler
FieldTypeHandler <|.. DefaultFieldTypeHandler

interface TranslationMap {
  + resolveTable(sourceTable: String): String
  + resolveField(sourceTable: String,
      sourceField: String): String
}

note right of TranslationMap
  passthrough: se la traduzione
  non esiste restituisce il nome
  originale invariato
end note

class MigrationWriter {
  - dest: DataSource
  - translationMap: TranslationMap
  - typeHandlers: List<FieldTypeHandler>
  + write(ctx: RowContext): void
  - insertRow(destTable: String,
      fields: Map<String, Object>): Long
  - buildInsert(destTable: String,
      fields: Map<String, Object>): String
  - isFkField(table: String,
      field: String): boolean
  - referencedTable(table: String,
      field: String): String
  - resolveSqlType(table: String,
      field: String): int
}

MigrationWriter ..> RowContext : legge
MigrationWriter ..> TableKey : risolve FK
MigrationWriter "1" o-- "many" FieldTypeHandler
MigrationWriter ..> TranslationMap : traduce nomi

class MigrationEngine {
  - seedTable: String
  - visitor: MigrationVisitor
  - writer: MigrationWriter
  + MigrationEngine(seedTable: String,
      visitor: MigrationVisitor,
      writer: MigrationWriter)
  + migrate(seedId: Long): void
}

MigrationEngine "1" *-- "1" MigrationVisitor
MigrationEngine "1" *-- "1" MigrationWriter

@enduml
```

---

## Sequence diagram

### Fase di visita

```plantuml
@startuml

skinparam defaultFontName monospaced
skinparam sequenceArrowThickness 1
skinparam ParticipantBorderThickness 1

actor Client
participant MigrationEngine
participant MigrationVisitor
participant AdjacencyTable
participant RowContext
database SourceDB

== Bootstrap ==
Client -> MigrationEngine : migrate(seedId)
MigrationEngine -> RowContext : new()
MigrationEngine -> MigrationVisitor : visit(TableKey(seedTable, seedId), ctx)

== DFS ricorsiva ==
MigrationVisitor -> RowContext : isVisited(key)?

alt già visitata
  RowContext --> MigrationVisitor : true → return
else non ancora visitata
  RowContext --> MigrationVisitor : false → procedi

  MigrationVisitor -> SourceDB : fetchRow(table, id)
  SourceDB --> MigrationVisitor : SourceRow
  MigrationVisitor -> RowContext : put(key, row)

  MigrationVisitor -> AdjacencyTable : get(table)
  AdjacencyTable --> MigrationVisitor : AdjacencyEntry

  loop per ogni FK in entry.fkRelations
    note over MigrationVisitor
      l'ID si legge dalla riga corrente:
      fkId = row.get(fk.joinField)
    end note
    MigrationVisitor -> MigrationVisitor : visit(
      TableKey(fk.relatedTable, fkId), ctx)
  end

  loop per ogni REFERENCE in entry.referenceRelations
    note over MigrationVisitor
      l'ID del padre è già noto,
      si cercano le righe figlie
    end note
    MigrationVisitor -> SourceDB : fetchChildren(
      ref.relatedTable,
      ref.joinField,
      key.id)
    SourceDB --> MigrationVisitor : List<SourceRow>

    loop per ogni SourceRow figlia
      MigrationVisitor -> MigrationVisitor : visit(
        TableKey(ref.relatedTable, child.getId()), ctx)
    end
  end

  note over MigrationVisitor
    post-order: tutti i figli visitati
  end note
  MigrationVisitor -> RowContext : insertionOrder.add(key)
end

@enduml
```

### Fase di scrittura

```plantuml
@startuml

skinparam defaultFontName monospaced
skinparam sequenceArrowThickness 1
skinparam ParticipantBorderThickness 1

participant MigrationEngine
participant MigrationWriter
participant TranslationMap
participant FieldTypeHandler
participant RowContext
database DestDB

MigrationEngine -> MigrationWriter : write(ctx)

loop per ogni key in ctx.insertionOrder
  MigrationWriter -> RowContext : get(key) → SourceRow
  MigrationWriter -> TranslationMap : resolveTable(key.table)
  TranslationMap --> MigrationWriter : destTable

  loop per ogni campo della riga
    alt campo FK
      note over MigrationWriter
        traduce srcId → dstId
        tramite idMaps
      end note
      MigrationWriter -> RowContext : resolveId(
        TableKey(referencedTable, srcId))
      RowContext --> MigrationWriter : dstId
    else campo normale
      MigrationWriter -> MigrationWriter : usa valore direttamente
    end

    MigrationWriter -> TranslationMap : resolveField(key.table, field)
    TranslationMap --> MigrationWriter : destField

    MigrationWriter -> FieldTypeHandler : canHandle(value, sqlType)?
    alt handler trovato
      FieldTypeHandler --> MigrationWriter : true
      MigrationWriter -> FieldTypeHandler : setParameter(ps, index,
        value, sqlType)
    else nessun handler specifico
      note over MigrationWriter
        DefaultFieldTypeHandler
        delega a setObject
      end note
    end
  end

  MigrationWriter -> DestDB : INSERT INTO destTable(destField, ...)
  DestDB --> MigrationWriter : generatedDstId
  MigrationWriter -> RowContext : registerIdMapping(key, generatedDstId)
end

MigrationEngine --> Client : done

@enduml
```