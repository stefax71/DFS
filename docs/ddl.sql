CREATE TABLE `Soggetto` (
    `IdSoggetto` integer PRIMARY KEY,
    `Nome` varchar(255),
    `Cognome` varchar(255),
    `UltimaVersione` integer,
    `UltimiDatiVariabili` integer
);

CREATE TABLE `DatiVariabili` (
     `IdDatiVariabili` integer PRIMARY KEY,
     `Indirizzo` varchar(255),
     `Telefono` varchar(255)
);

CREATE TABLE `Versione` (
    `IdVersione` integer PRIMARY KEY,
    `IdSoggetto` integer,
    `IdDatiVariabili` integer
);

ALTER TABLE `Soggetto` ADD FOREIGN KEY (`UltimaVersione`) REFERENCES `Versione` (`IdVersione`);

ALTER TABLE `Soggetto` ADD FOREIGN KEY (`UltimiDatiVariabili`) REFERENCES `DatiVariabili` (`IdDatiVariabili`);

ALTER TABLE `Versione` ADD FOREIGN KEY (`IdSoggetto`) REFERENCES `Soggetto` (`IdSoggetto`);

ALTER TABLE `Versione` ADD FOREIGN KEY (`IdDatiVariabili`) REFERENCES `DatiVariabili` (`IdDatiVariabili`);
