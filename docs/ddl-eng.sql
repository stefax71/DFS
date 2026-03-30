CREATE TABLE `Subject` (
    `SubjectId` integer PRIMARY KEY,
    `FirstName` varchar(255),
    `LastName` varchar(255),
    `LatestVersion` integer,
    `LatestVariableData` integer
);

CREATE TABLE `VariableData` (
    `VariableDataId` integer PRIMARY KEY,
    `Address` varchar(255),
    `Phone` varchar(255)
);

CREATE TABLE `Version` (
    `VersionId` integer PRIMARY KEY,
    `SubjectId` integer,
    `VariableDataId` integer
);

ALTER TABLE `Subject` ADD FOREIGN KEY (`LatestVersion`) REFERENCES `Version` (`VersionId`);

ALTER TABLE `Subject` ADD FOREIGN KEY (`LatestVariableData`) REFERENCES `VariableData` (`VariableDataId`);

ALTER TABLE `Version` ADD FOREIGN KEY (`SubjectId`) REFERENCES `Subject` (`SubjectId`);

ALTER TABLE `Version` ADD FOREIGN KEY (`VariableDataId`) REFERENCES `VariableData` (`VariableDataId`);
