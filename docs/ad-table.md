# Tabella di adiacenza

## Cos'è

La tabella di adiacenza è la struttura dati centrale del sistema di migrazione. Rappresenta il grafo delle dipendenze tra le tabelle del database sorgente, precalcolato una volta sola al bootstrap e consultato durante tutta la fase di visita.

Ogni tabella raggiungibile dal seed è un nodo del grafo. Ogni FK o reference tra tabelle è un arco. La tabella di adiacenza mantiene questi archi divisi in due liste distinte per ogni nodo, perché i due tipi di relazione si comportano diversamente durante la visita DFS.

---

## Struttura

### `AdjacencyTable`

Contenitore immutabile. Mappa ogni nome di tabella (uppercase) alla sua `AdjacencyEntry`.

```
entries: Map<String, AdjacencyEntry>
prefix:  String
```

Il costruttore è package-private — solo `AdjacencyTableBuilder` può istanziarla.

### `AdjacencyEntry`

Rappresenta un nodo del grafo. Contiene le relazioni uscenti divise per tipo.

```
fkRelations:        List<TableRelation>
referenceRelations: List<TableRelation>
```

### `TableRelation`

Rappresenta un arco del grafo. Descrive una singola relazione verso un'altra tabella.

```
relatedTable: String        -- tabella collegata (uppercase)
joinField:    String        -- campo usato per il join (uppercase)
relationType: RelationType  -- FK o REFERENCE
```

Il significato di `joinField` dipende dal tipo:

- **FK** — il campo si trova nella tabella corrente. Il suo valore è l'ID da cercare nella tabella collegata.
- **REFERENCE** — il campo si trova nella tabella collegata. Si usa l'ID della tabella corrente come filtro per trovare le righe figlie.

---

## Costruzione via JDBC

`AdjacencyTableBuilder` costruisce la tabella navigando i metadati del database tramite `DatabaseMetaData`. La costruzione è una DFS che parte dal seed e visita solo le tabelle raggiungibili che rispettano il prefisso configurato.

### Prefisso

Tutte le tabelle vengono normalizzate in uppercase prima di qualsiasi confronto. Il prefisso viene anch'esso normalizzato in uppercase al momento della configurazione. Una tabella è ammessa se il suo nome inizia con il prefisso:

```java
table.toUpperCase().startsWith(prefix.toUpperCase())
```

Questo garantisce la compatibilità tra database con convenzioni diverse — Oracle lavora in uppercase, PostgreSQL in lowercase, la normalizzazione rende il confronto uniforme.

### Algoritmo

```
visit(table):
  se table già in entries → return
  se table non rispetta il prefisso → return

  leggi FK uscenti via getImportedKeys()
  per ogni FK:
    se fkTable rispetta il prefisso:
      aggiungi TableRelation(FK, fkTable, joinField) a fkRelations
      visit(fkTable)                    ← ricorsione

  leggi references entranti via getExportedKeys()
  per ogni reference:
    se refTable rispetta il prefisso:
      aggiungi TableRelation(REFERENCE, refTable, joinField) a referenceRelations
      visit(refTable)                   ← ricorsione

  entries.put(table, AdjacencyEntry(fkRelations, referenceRelations))
```

Il controllo `già in entries` funge da visited set — evita cicli e visite duplicate.

### Esempio

Dato il seguente schema con prefisso `"SOGG_"`:

```
SOGG_SOGGETTO.ULTIMI_DATI_VARIABILI → SOGG_DATIVARIABILI.ID
SOGG_SOGGETTO.ULTIMA_VERSIONE       → SOGG_VERSIONE.ID
SOGG_VERSIONE.ID_SOGGETTO           → SOGG_SOGGETTO.ID
SOGG_VERSIONE.ID_DATI_VARIABILI     → SOGG_DATIVARIABILI.ID
```

La tabella di adiacenza risultante, partendo dal seed `SOGG_SOGGETTO`:

```
SOGG_SOGGETTO:
  fkRelations:
    - relatedTable: SOGG_DATIVARIABILI
      joinField:    ULTIMI_DATI_VARIABILI
    - relatedTable: SOGG_VERSIONE
      joinField:    ULTIMA_VERSIONE
  referenceRelations:
    - relatedTable: SOGG_VERSIONE
      joinField:    ID_SOGGETTO

SOGG_VERSIONE:
  fkRelations:
    - relatedTable: SOGG_SOGGETTO
      joinField:    ID_SOGGETTO
    - relatedTable: SOGG_DATIVARIABILI
      joinField:    ID_DATI_VARIABILI
  referenceRelations: []

SOGG_DATIVARIABILI:
  fkRelations:        []
  referenceRelations: []
```

---

## Serializzazione

Una volta costruita, la tabella di adiacenza può essere serializzata su file JSON o YAML tramite `AdjacencyTableSerializer`. Questo permette di non ricalcolare i metadati JDBC ad ogni esecuzione — utile quando lo schema del database sorgente è stabile.

```java
AdjacencyTableSerializer serializer = new JsonAdjacencyTableSerializer();

// scrittura
serializer.serialize(adjacencyTable, new FileWriter("adjacency.json"));

// lettura — il builder ricostruisce l'oggetto dalla Map grezza
AdjacencyTable loaded = builder.load(new FileReader("adjacency.json"), serializer);
```

Il serializer restituisce una `Map<String, AdjacencyEntry>` grezza — è il builder che chiama il costruttore package-private di `AdjacencyTable`. In questo modo il controllo sulla costruzione dell'oggetto rimane sempre in capo al builder, indipendentemente dalla sorgente dei dati.

---

## Utilizzo durante la migrazione

Durante la DFS di migrazione, il `MigrationVisitor` consulta la tabella di adiacenza per sapere quali tabelle visitare a partire da quella corrente:

```java
AdjacencyEntry entry = adjacencyTable.get(currentTable);

// FK: l'ID da visitare si legge dalla riga corrente
for (TableRelation fk : entry.fkRelations()) {
Long fkId = currentRow.get(fk.joinField());
visit(TableKey.of(fk.relatedTable(), fkId), ctx);
        }

// REFERENCE: si cercano le righe figlie nel DB
        for (TableRelation ref : entry.referenceRelations()) {
List<SourceRow> children = fetchChildren(ref.relatedTable(), ref.joinField(), currentId);
    for (SourceRow child : children) {
visit(TableKey.of(ref.relatedTable(), child.getId()), ctx);
        }
        }
```

La tabella di adiacenza è precalcolata e immutabile — il lookup è O(1) e thread-safe per costruzione.

---

## Class diagram

```plantuml
@startuml

skinparam classAttributeIconSize 0
skinparam defaultFontName monospaced
skinparam classBorderThickness 1
skinparam ArrowThickness 1

enum RelationType {
  FK
  REFERENCE
}

class TableRelation {
  + relatedTable: String
  + joinField: String
  + relationType: RelationType
  + TableRelation(relatedTable: String,
      joinField: String,
      relationType: RelationType)
}

TableRelation o-- RelationType

class AdjacencyEntry {
  + fkRelations: List<TableRelation>
  + referenceRelations: List<TableRelation>
  + AdjacencyEntry(fkRelations: List<TableRelation>,
      referenceRelations: List<TableRelation>)
}

AdjacencyEntry "1" o-- "many" TableRelation

class AdjacencyTable {
  - entries: Map<String, AdjacencyEntry>
  - prefix: String
  ~ AdjacencyTable(entries: Map<String, AdjacencyEntry>,
      prefix: String)
  + get(table: String): AdjacencyEntry
  + tables(): Set<String>
}

note right of AdjacencyTable
  costruttore package-private:
  solo AdjacencyTableBuilder
  può istanziarla
end note

AdjacencyTable "1" *-- "many" AdjacencyEntry

class AdjacencyTableBuilder {
  - dataSource: DataSource
  - prefix: String
  + AdjacencyTableBuilder(dataSource: DataSource,
      prefix: String)
  + build(seedTable: String): AdjacencyTable
  + load(in: Reader,
      serializer: AdjacencyTableSerializer): AdjacencyTable
  - visit(meta: DatabaseMetaData,
      table: String,
      entries: Map<String, AdjacencyEntry>): void
  - isAllowed(table: String): boolean
}

AdjacencyTableBuilder ..> AdjacencyTable : crea

interface AdjacencyTableSerializer {
  + serialize(table: AdjacencyTable,
      out: Writer): void
  + deserialize(in: Reader): Map<String, AdjacencyEntry>
}

class JsonAdjacencyTableSerializer {
  + serialize(table: AdjacencyTable,
      out: Writer): void
  + deserialize(in: Reader): Map<String, AdjacencyEntry>
}

class YamlAdjacencyTableSerializer {
  + serialize(table: AdjacencyTable,
      out: Writer): void
  + deserialize(in: Reader): Map<String, AdjacencyEntry>
}

AdjacencyTableSerializer <|.. JsonAdjacencyTableSerializer
AdjacencyTableSerializer <|.. YamlAdjacencyTableSerializer
AdjacencyTableBuilder ..> AdjacencyTableSerializer : delega parsing

note right of AdjacencyTableSerializer
  serialize: AdjacencyTable → file
  deserialize: file → Map grezza
  è il builder che costruisce
  AdjacencyTable dalla Map
end note

@enduml
```

---

## Sequence diagram

### Costruzione via JDBC

```plantuml
@startuml

skinparam defaultFontName monospaced
skinparam sequenceArrowThickness 1
skinparam ParticipantBorderThickness 1

actor Client
participant AdjacencyTableBuilder
participant DatabaseMetaData
participant AdjacencyTable

== Bootstrap ==
Client -> AdjacencyTableBuilder : new(dataSource, prefix)
Client -> AdjacencyTableBuilder : build(seedTable)
AdjacencyTableBuilder -> DatabaseMetaData : getConnection().getMetaData()

== DFS sui metadati ==
AdjacencyTableBuilder -> AdjacencyTableBuilder : visit(seedTable, entries)

loop DFS ricorsiva
  AdjacencyTableBuilder -> AdjacencyTableBuilder : isAllowed(table)?

  alt tabella non rispetta il prefisso
    AdjacencyTableBuilder -> AdjacencyTableBuilder : return
  else tabella già in entries
    AdjacencyTableBuilder -> AdjacencyTableBuilder : return
  else procedi

    AdjacencyTableBuilder -> DatabaseMetaData : getImportedKeys(table)
    DatabaseMetaData --> AdjacencyTableBuilder : ResultSet FK uscenti

    loop per ogni FK
      AdjacencyTableBuilder -> AdjacencyTableBuilder : isAllowed(fkTable)?
      alt ammessa
        AdjacencyTableBuilder -> AdjacencyTableBuilder : aggiungi TableRelation(FK,
          fkTable, joinField)
        AdjacencyTableBuilder -> AdjacencyTableBuilder : visit(fkTable, entries)
      end
    end

    AdjacencyTableBuilder -> DatabaseMetaData : getExportedKeys(table)
    DatabaseMetaData --> AdjacencyTableBuilder : ResultSet references entranti

    loop per ogni REFERENCE
      AdjacencyTableBuilder -> AdjacencyTableBuilder : isAllowed(refTable)?
      alt ammessa
        AdjacencyTableBuilder -> AdjacencyTableBuilder : aggiungi TableRelation(REFERENCE,
          refTable, joinField)
        AdjacencyTableBuilder -> AdjacencyTableBuilder : visit(refTable, entries)
      end
    end

    AdjacencyTableBuilder -> AdjacencyTableBuilder : entries.put(table,
      AdjacencyEntry(fkRelations, referenceRelations))
  end
end

== Costruzione oggetto finale ==
AdjacencyTableBuilder -> AdjacencyTable : new(entries, prefix)
AdjacencyTable --> AdjacencyTableBuilder : istanza
AdjacencyTableBuilder --> Client : AdjacencyTable

@enduml
```

### Serializzazione e caricamento da file

```plantuml
@startuml

skinparam defaultFontName monospaced
skinparam sequenceArrowThickness 1
skinparam ParticipantBorderThickness 1

actor Client
participant AdjacencyTableBuilder
participant AdjacencyTableSerializer
participant AdjacencyTable

== Serializzazione ==
Client -> AdjacencyTableSerializer : serialize(adjacencyTable, writer)
note right of AdjacencyTableSerializer
  scrive entries e prefix
  in JSON o YAML
end note
AdjacencyTableSerializer --> Client : void

== Caricamento da file ==
Client -> AdjacencyTableBuilder : load(reader, serializer)
AdjacencyTableBuilder -> AdjacencyTableSerializer : deserialize(reader)
AdjacencyTableSerializer --> AdjacencyTableBuilder : Map<String, AdjacencyEntry>
note right of AdjacencyTableBuilder
  il builder ricostruisce
  l'oggetto con il costruttore
  package-private
end note
AdjacencyTableBuilder -> AdjacencyTable : new(entries, prefix)
AdjacencyTable --> AdjacencyTableBuilder : istanza
AdjacencyTableBuilder --> Client : AdjacencyTable

@enduml
```