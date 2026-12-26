-- FiMaLib database schema 1.9.0: upgrade from 1.8.0 (static 1.8.0 to 1.9.0).
--
-- All countries of ISO 3166-1, some historical ones, an entry for supranational
-- issuers, and groups of countries with their members over time. Run
-- roles-1.9.0.sql afterwards, there are new tables. Existing countries keep
-- their number and name. Fails without changing anything if the installed
-- version is not 1.8.0.

USE fimalib_static;

-- Fails with "Duplicate entry 'static'" if the version is not 1.8.
INSERT INTO tblVersions
SELECT * FROM tblVersions WHERE pkSchemaName = 'static' AND (fldMajorVersion <> 1 OR fldMinorVersion <> 8);

ALTER TABLE tblCountries
    COMMENT = 'Countries and territories, including historical ones, and one entry for supranational issuers',
    MODIFY fldISOCode VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'ISO 3166-1, two letters, only official codes in use',
    ADD fldCountryCode VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'ISO code, else XK, four letters of ISO 3166-3 for historical countries, or SNAT' AFTER fldISOCode,
    ADD fldCountryCode3 VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'three letters: ISO 3166-1, former ISO code or XKX' AFTER fldCountryCode,
    ADD fldISONumeric VARCHAR(32) COLLATE utf8mb4_bin NULL COMMENT 'ISO 3166-1 and UN M49, three digits' AFTER fldCountryCode3,
    ADD fldCountryKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL DEFAULT 'country' AFTER fldISONumeric,
    MODIFY fldExistsFrom DATE NULL COMMENT 'empty = not recorded',
    MODIFY fldExistsTo DATE NULL COMMENT 'last day, empty = still exists',
    MODIFY fkSuccessorID BIGINT NULL COMMENT 'empty if there are several',
    ADD UNIQUE KEY uqCountries_CountryCode (fldCountryCode),
    ADD UNIQUE KEY uqCountries_CountryCode3 (fldCountryCode3),
    ADD CONSTRAINT ckCountries_CountryKind CHECK (fldCountryKind IN ('country', 'supranational')),
    ADD CONSTRAINT ckCountries_Period CHECK (fldExistsTo >= fldExistsFrom);

CREATE TABLE tblCountryGroups (
    pkfkInstrumentID BIGINT NOT NULL,
    fldGroupCode VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    fldGroupKind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL COMMENT 'a country is in one continent and at most one region',
    fldDefinition TEXT NULL COMMENT 'who belongs to it, with its source',
    PRIMARY KEY (pkfkInstrumentID),
    UNIQUE KEY uqCountryGroups_GroupCode (fldGroupCode),
    CONSTRAINT fkCountryGroups_InstrumentID FOREIGN KEY (pkfkInstrumentID) REFERENCES tblInstruments (pkInstrumentID),
    CONSTRAINT ckCountryGroups_GroupKind CHECK (fldGroupKind IN ('continent', 'region', 'organisation', 'currencyArea', 'custom'))
) COMMENT = 'Groups of countries: continents, regions, EU, euro area, own groups';

CREATE TABLE tblCountryGroupMembers (
    pkfkGroupID BIGINT NOT NULL,
    pkfkCountryID BIGINT NOT NULL,
    pkStartDate DATE NOT NULL COMMENT 'first day, 1000-01-01 = always',
    fldEndDate DATE NULL COMMENT 'last day, empty = still a member',
    PRIMARY KEY (pkfkGroupID, pkfkCountryID, pkStartDate),
    CONSTRAINT fkCountryGroupMembers_GroupID FOREIGN KEY (pkfkGroupID) REFERENCES tblCountryGroups (pkfkInstrumentID),
    CONSTRAINT fkCountryGroupMembers_CountryID FOREIGN KEY (pkfkCountryID) REFERENCES tblCountries (pkfkInstrumentID),
    CONSTRAINT ckCountryGroupMembers_Period CHECK (fldEndDate >= pkStartDate)
) COMMENT = 'Members of a group of countries with validity. A country that comes back gets a new row';

INSERT INTO tblInstrumentTypes (pkInstrumentTypeID, fkParentInstrumentTypeID, fldInstrumentTypeName, fldFamily, fldTableName, fldSinceVersion) VALUES
    (4, 1, 'Country group', 'party', 'tblCountryGroups', '1.9.0');

-- Countries. The import derives the same UUIDs from the codes.

CREATE TEMPORARY TABLE tmpCountries (
    uuid UUID NOT NULL,
    code VARCHAR(32) COLLATE utf8mb4_bin NOT NULL PRIMARY KEY,
    iso VARCHAR(32) COLLATE utf8mb4_bin NULL,
    code3 VARCHAR(32) COLLATE utf8mb4_bin NULL,
    isoNumeric VARCHAR(32) COLLATE utf8mb4_bin NULL,
    name VARCHAR(256) NOT NULL,
    existsFrom DATE NULL,
    existsTo DATE NULL,
    successor VARCHAR(32) COLLATE utf8mb4_bin NULL,
    id BIGINT NULL
);

INSERT INTO tmpCountries (uuid, code, iso, code3, isoNumeric, name, existsFrom, existsTo, successor) VALUES
    ('c5bd9435-8d95-3e03-8451-23901419db46', 'AD', 'AD', 'AND', '020', 'Andorra', NULL, NULL, NULL),
    ('89216159-49ca-39dd-8860-368cc902cc2f', 'AE', 'AE', 'ARE', '784', 'United Arab Emirates', NULL, NULL, NULL),
    ('2278a8ba-0530-3aa2-90f3-02a198a998d6', 'AF', 'AF', 'AFG', '004', 'Afghanistan', NULL, NULL, NULL),
    ('dbda92bc-6340-3a44-800a-194e6a1b9c41', 'AG', 'AG', 'ATG', '028', 'Antigua and Barbuda', NULL, NULL, NULL),
    ('5f6499b0-b18a-3cf4-be3f-237005768e21', 'AI', 'AI', 'AIA', '660', 'Anguilla', NULL, NULL, NULL),
    ('1cd1ff24-d156-3bcd-b500-dbdb38f3bfd3', 'AL', 'AL', 'ALB', '008', 'Albania', NULL, NULL, NULL),
    ('3e25197c-eab8-3849-b840-4c8029104d9e', 'AM', 'AM', 'ARM', '051', 'Armenia', NULL, NULL, NULL),
    ('300e1db8-c0dd-35a1-ab7b-f802c474c48b', 'AO', 'AO', 'AGO', '024', 'Angola', NULL, NULL, NULL),
    ('b212b075-f663-3f9a-a0eb-8bb7e59734e1', 'AQ', 'AQ', 'ATA', '010', 'Antarctica', NULL, NULL, NULL),
    ('bae92c16-1bd7-385f-9f32-02f76c69bd5c', 'AR', 'AR', 'ARG', '032', 'Argentina', NULL, NULL, NULL),
    ('5279140d-f683-320d-9aac-aba1abf7ff41', 'AS', 'AS', 'ASM', '016', 'American Samoa', NULL, NULL, NULL),
    ('87680659-3aa2-3f51-8165-1af4922fe59d', 'AT', 'AT', 'AUT', '040', 'Austria', NULL, NULL, NULL),
    ('a3c24386-5dc4-339e-b9e3-f49abdaa7e72', 'AU', 'AU', 'AUS', '036', 'Australia', NULL, NULL, NULL),
    ('29e1b335-1456-3088-bb3a-26befea846b0', 'AW', 'AW', 'ABW', '533', 'Aruba', NULL, NULL, NULL),
    ('2113df55-b92f-33e4-8007-0238e509def0', 'AX', 'AX', 'ALA', '248', 'Åland Islands', NULL, NULL, NULL),
    ('b5474427-2e7c-3d7f-a85f-4c9a78379095', 'AZ', 'AZ', 'AZE', '031', 'Azerbaijan', NULL, NULL, NULL),
    ('ceca3662-5758-30f7-8f3c-e6a0979fdc2b', 'BA', 'BA', 'BIH', '070', 'Bosnia and Herzegovina', NULL, NULL, NULL),
    ('d13bfb06-31d0-389e-a38e-d63a1ebe3827', 'BB', 'BB', 'BRB', '052', 'Barbados', NULL, NULL, NULL),
    ('207e2689-b26f-312f-96ea-1cdfbf1512f5', 'BD', 'BD', 'BGD', '050', 'Bangladesh', NULL, NULL, NULL),
    ('eb3466bd-093e-3c71-9430-c3b2d5c01fd7', 'BE', 'BE', 'BEL', '056', 'Belgium', NULL, NULL, NULL),
    ('c186f59b-1e7b-3061-a7f1-7c186ce6788e', 'BF', 'BF', 'BFA', '854', 'Burkina Faso', NULL, NULL, NULL),
    ('9bd73acd-3bdd-3681-bf22-6f7c3d1e7d31', 'BG', 'BG', 'BGR', '100', 'Bulgaria', NULL, NULL, NULL),
    ('f3b6e39d-54d9-3b87-b75e-6ae147c7b257', 'BH', 'BH', 'BHR', '048', 'Bahrain', NULL, NULL, NULL),
    ('43c89a63-68eb-304a-b940-1dc0b5d414b4', 'BI', 'BI', 'BDI', '108', 'Burundi', NULL, NULL, NULL),
    ('86d05718-2123-3696-b442-81f3869f6f55', 'BJ', 'BJ', 'BEN', '204', 'Benin', NULL, NULL, NULL),
    ('d0f99839-bd31-3233-9ef8-9770d6824183', 'BL', 'BL', 'BLM', '652', 'Saint Barthélemy', NULL, NULL, NULL),
    ('90da0e60-f94d-3409-8000-6c3886c787bd', 'BM', 'BM', 'BMU', '060', 'Bermuda', NULL, NULL, NULL),
    ('65bc35ab-a888-3100-9444-5aa43d1292f1', 'BN', 'BN', 'BRN', '096', 'Brunei', NULL, NULL, NULL),
    ('096d5813-2527-3fbe-b6b9-3b98bff189a7', 'BO', 'BO', 'BOL', '068', 'Bolivia', NULL, NULL, NULL),
    ('b9e106e1-3546-3b63-80e7-3c785f99fa61', 'BQ', 'BQ', 'BES', '535', 'Bonaire, Sint Eustatius and Saba', NULL, NULL, NULL),
    ('9d6567a2-42f8-3c4a-86c2-ffb734e2de52', 'BR', 'BR', 'BRA', '076', 'Brazil', NULL, NULL, NULL),
    ('4b9ffc70-e609-3754-8650-e10f09e37d37', 'BS', 'BS', 'BHS', '044', 'Bahamas', NULL, NULL, NULL),
    ('5d0c7ec0-8826-30d2-bca1-704030e8855d', 'BT', 'BT', 'BTN', '064', 'Bhutan', NULL, NULL, NULL),
    ('3176098b-3168-369e-bfe8-cff1eda81ae1', 'BV', 'BV', 'BVT', '074', 'Bouvet Island', NULL, NULL, NULL),
    ('bf3e2f12-5ce3-315e-a55b-0d565d109c92', 'BW', 'BW', 'BWA', '072', 'Botswana', NULL, NULL, NULL),
    ('7758ae42-d3ab-3e27-995f-b7adb0c48ab7', 'BY', 'BY', 'BLR', '112', 'Belarus', NULL, NULL, NULL),
    ('50373f87-a959-31fb-a017-5fdb28139bca', 'BZ', 'BZ', 'BLZ', '084', 'Belize', NULL, NULL, NULL),
    ('dc73b916-9187-3db5-8eee-78ed9d375ea0', 'CA', 'CA', 'CAN', '124', 'Canada', NULL, NULL, NULL),
    ('35973a03-e6a6-3323-9f46-222f274af785', 'CC', 'CC', 'CCK', '166', 'Cocos (Keeling) Islands', NULL, NULL, NULL),
    ('8659d838-2139-39f9-8a09-bd518b419cfc', 'CD', 'CD', 'COD', '180', 'Congo, Democratic Republic of the', NULL, NULL, NULL),
    ('31886efe-7575-35e3-983b-d7a09e1178ad', 'CF', 'CF', 'CAF', '140', 'Central African Republic', NULL, NULL, NULL),
    ('bd183a78-b2e5-3a55-b2b4-03204b84ebd4', 'CG', 'CG', 'COG', '178', 'Congo', NULL, NULL, NULL),
    ('0b961398-ac1b-3c2c-b006-28faf3892bc9', 'CH', 'CH', 'CHE', '756', 'Switzerland', NULL, NULL, NULL),
    ('b22f7c09-d110-39dc-8913-f8921381f882', 'CI', 'CI', 'CIV', '384', 'Côte d''Ivoire', NULL, NULL, NULL),
    ('ff5b3bda-8945-3b44-96f3-c0c73e1c7bc6', 'CK', 'CK', 'COK', '184', 'Cook Islands', NULL, NULL, NULL),
    ('14d36a9b-56ac-341a-88c7-9a7310f9b19c', 'CL', 'CL', 'CHL', '152', 'Chile', NULL, NULL, NULL),
    ('1adbb675-489d-30ab-acde-c2dae73940a4', 'CM', 'CM', 'CMR', '120', 'Cameroon', NULL, NULL, NULL),
    ('27fd46e3-fe3d-30d6-9b8c-2c290466b68a', 'CN', 'CN', 'CHN', '156', 'China', NULL, NULL, NULL),
    ('0305d0ff-2b88-36b2-afa9-1f5934d137aa', 'CO', 'CO', 'COL', '170', 'Colombia', NULL, NULL, NULL),
    ('85406951-cbd6-39ef-b7c5-4f882ed5673a', 'CR', 'CR', 'CRI', '188', 'Costa Rica', NULL, NULL, NULL),
    ('ed5b6c9a-eb26-358e-8358-168766653783', 'CU', 'CU', 'CUB', '192', 'Cuba', NULL, NULL, NULL),
    ('c737d10f-dff5-387a-b14d-3a873041a4b0', 'CV', 'CV', 'CPV', '132', 'Cabo Verde', NULL, NULL, NULL),
    ('1b9d739e-7eff-3c13-a912-e793da64bb7d', 'CW', 'CW', 'CUW', '531', 'Curaçao', NULL, NULL, NULL),
    ('25eff4c6-7898-33de-bde9-b74980bc1d4f', 'CX', 'CX', 'CXR', '162', 'Christmas Island', NULL, NULL, NULL),
    ('194d8be8-f175-357d-b11b-7aa6a11bc8b5', 'CY', 'CY', 'CYP', '196', 'Cyprus', NULL, NULL, NULL),
    ('a97562e0-5d2f-3b38-a04a-8442db419598', 'CZ', 'CZ', 'CZE', '203', 'Czechia', NULL, NULL, NULL),
    ('c94cfd92-f6a1-3042-9740-0c60650dd948', 'DE', 'DE', 'DEU', '276', 'Germany', NULL, NULL, NULL),
    ('805394c5-4e25-3514-abd2-43e0c4dcdf11', 'DJ', 'DJ', 'DJI', '262', 'Djibouti', NULL, NULL, NULL),
    ('dd91a1cd-b306-3d4c-a12f-62bdfd108a66', 'DK', 'DK', 'DNK', '208', 'Denmark', NULL, NULL, NULL),
    ('f071278e-b1cf-3465-8c00-1019a461be1e', 'DM', 'DM', 'DMA', '212', 'Dominica', NULL, NULL, NULL),
    ('0c82de06-4fbd-30bf-987b-bdda890c3c07', 'DO', 'DO', 'DOM', '214', 'Dominican Republic', NULL, NULL, NULL),
    ('7d2514fc-72b1-31eb-888b-7203a54f1c84', 'DZ', 'DZ', 'DZA', '012', 'Algeria', NULL, NULL, NULL),
    ('fd882750-5dea-3d36-bff6-18f30462fe3a', 'EC', 'EC', 'ECU', '218', 'Ecuador', NULL, NULL, NULL),
    ('51ac0ceb-f440-3ddb-a5ff-bcc662091bdc', 'EE', 'EE', 'EST', '233', 'Estonia', NULL, NULL, NULL),
    ('3b165c35-39f3-35bb-b33c-8510245e8507', 'EG', 'EG', 'EGY', '818', 'Egypt', NULL, NULL, NULL),
    ('d056a703-4531-3bba-bafc-a1dabb8f192a', 'EH', 'EH', 'ESH', '732', 'Western Sahara', NULL, NULL, NULL),
    ('0e8c8b19-39d9-3f94-81ab-3640e980e03b', 'ER', 'ER', 'ERI', '232', 'Eritrea', NULL, NULL, NULL),
    ('2fe71617-714d-3f02-be6c-b3921cea1489', 'ES', 'ES', 'ESP', '724', 'Spain', NULL, NULL, NULL),
    ('23f546de-0a21-381b-98ea-435cef2c51c9', 'ET', 'ET', 'ETH', '231', 'Ethiopia', NULL, NULL, NULL),
    ('e5fc0cc1-3a89-3dbc-8a27-85b3a00d078a', 'FI', 'FI', 'FIN', '246', 'Finland', NULL, NULL, NULL),
    ('8268501a-1d52-3adb-944f-09ee04429f2e', 'FJ', 'FJ', 'FJI', '242', 'Fiji', NULL, NULL, NULL),
    ('38345357-c1ef-399c-95f8-4e74953a74fc', 'FK', 'FK', 'FLK', '238', 'Falkland Islands', NULL, NULL, NULL),
    ('dc2d70f6-1191-3d83-b199-ea7741bc23e6', 'FM', 'FM', 'FSM', '583', 'Micronesia, Federated States of', NULL, NULL, NULL),
    ('5e158f4c-2ba9-3969-a698-ea6a2bc570a9', 'FO', 'FO', 'FRO', '234', 'Faroe Islands', NULL, NULL, NULL),
    ('30b40549-20a4-3e81-938a-fce9a2718a2c', 'FR', 'FR', 'FRA', '250', 'France', NULL, NULL, NULL),
    ('58218e54-6aba-3edc-adec-c41c274098f1', 'GA', 'GA', 'GAB', '266', 'Gabon', NULL, NULL, NULL),
    ('409c3c9b-0ea4-3ca1-86b1-fe90686ed7c1', 'GB', 'GB', 'GBR', '826', 'United Kingdom', NULL, NULL, NULL),
    ('9f88d869-c4d9-39c0-b097-9b17dbbac971', 'GD', 'GD', 'GRD', '308', 'Grenada', NULL, NULL, NULL),
    ('cfde95b9-d61d-3c20-9ef4-86fe1415b711', 'GE', 'GE', 'GEO', '268', 'Georgia', NULL, NULL, NULL),
    ('0e015981-e2de-304a-8ec4-7fc413b1aa41', 'GF', 'GF', 'GUF', '254', 'French Guiana', NULL, NULL, NULL),
    ('8a2fcbc2-69bf-37a1-ab74-76e34c30be35', 'GG', 'GG', 'GGY', '831', 'Guernsey', NULL, NULL, NULL),
    ('e4355b14-83b5-3f78-b993-fa1a8f397dfb', 'GH', 'GH', 'GHA', '288', 'Ghana', NULL, NULL, NULL),
    ('a2484686-5365-352f-9d67-39564874d7f0', 'GI', 'GI', 'GIB', '292', 'Gibraltar', NULL, NULL, NULL),
    ('1d517e75-b252-35b6-a1d5-35bcc189af6b', 'GL', 'GL', 'GRL', '304', 'Greenland', NULL, NULL, NULL),
    ('b1ff4c3b-0bab-389d-9b50-172daeca84bd', 'GM', 'GM', 'GMB', '270', 'Gambia', NULL, NULL, NULL),
    ('1b3e780d-d59a-36e9-a0c1-a69ee4dc4dec', 'GN', 'GN', 'GIN', '324', 'Guinea', NULL, NULL, NULL),
    ('2477cc86-e899-3113-a836-72b54c987c7e', 'GP', 'GP', 'GLP', '312', 'Guadeloupe', NULL, NULL, NULL),
    ('5390180d-a1a5-36ea-acea-b6d5265b39aa', 'GQ', 'GQ', 'GNQ', '226', 'Equatorial Guinea', NULL, NULL, NULL),
    ('c3536cfa-fb5a-3a97-a06a-260f0d1835e0', 'GR', 'GR', 'GRC', '300', 'Greece', NULL, NULL, NULL),
    ('b9bcaa68-fe4a-3588-82ac-c73e841ca589', 'GS', 'GS', 'SGS', '239', 'South Georgia and the South Sandwich Islands', NULL, NULL, NULL),
    ('990505d9-02e0-3e0a-a9b6-9ba602f2072d', 'GT', 'GT', 'GTM', '320', 'Guatemala', NULL, NULL, NULL),
    ('35b37f98-ae25-32bc-a0d1-a2639e27c768', 'GU', 'GU', 'GUM', '316', 'Guam', NULL, NULL, NULL),
    ('e7268c0e-628c-3ddf-a5b9-283e9a16b45c', 'GW', 'GW', 'GNB', '624', 'Guinea-Bissau', NULL, NULL, NULL),
    ('3f5c245d-aeb8-3ee0-a86c-e35f0f2854fa', 'GY', 'GY', 'GUY', '328', 'Guyana', NULL, NULL, NULL),
    ('51ac4f8b-0701-3b2e-968d-192c7ec53791', 'HK', 'HK', 'HKG', '344', 'Hong Kong', NULL, NULL, NULL),
    ('fda4ad82-115b-3a59-95e2-05b00cbf0e07', 'HM', 'HM', 'HMD', '334', 'Heard Island and McDonald Islands', NULL, NULL, NULL),
    ('e170ce37-fb98-3d62-bc2d-07b7d36a0589', 'HN', 'HN', 'HND', '340', 'Honduras', NULL, NULL, NULL),
    ('b96867ff-b80f-3f5b-bd0d-dfd8aed54421', 'HR', 'HR', 'HRV', '191', 'Croatia', NULL, NULL, NULL),
    ('0880fbc6-8ec5-33f8-b4c1-3001be01369d', 'HT', 'HT', 'HTI', '332', 'Haiti', NULL, NULL, NULL),
    ('07140589-49c3-30c8-ad38-079ce03b936f', 'HU', 'HU', 'HUN', '348', 'Hungary', NULL, NULL, NULL),
    ('2c5e5ea1-b1b4-39d6-a8eb-1797eae18276', 'ID', 'ID', 'IDN', '360', 'Indonesia', NULL, NULL, NULL),
    ('3a0b981a-a094-3f62-b694-fcab7d908fc3', 'IE', 'IE', 'IRL', '372', 'Ireland', NULL, NULL, NULL),
    ('3ff4bde8-1948-33b7-a07e-d42273da0430', 'IL', 'IL', 'ISR', '376', 'Israel', NULL, NULL, NULL),
    ('78364e22-5351-3411-a662-cef19242a0a6', 'IM', 'IM', 'IMN', '833', 'Isle of Man', NULL, NULL, NULL),
    ('16ed8855-a880-3594-8a59-d8fa8c69bcb2', 'IN', 'IN', 'IND', '356', 'India', NULL, NULL, NULL),
    ('0eafff84-6e49-3655-88fc-4a41768e95b9', 'IO', 'IO', 'IOT', '086', 'British Indian Ocean Territory', NULL, NULL, NULL),
    ('9df68c9d-96fa-3f4c-8360-ad4906cb1e87', 'IQ', 'IQ', 'IRQ', '368', 'Iraq', NULL, NULL, NULL),
    ('a066907e-42b3-300e-a369-b477f1146896', 'IR', 'IR', 'IRN', '364', 'Iran', NULL, NULL, NULL),
    ('b557a0a6-513c-3ff0-a5e1-c00c3daa1393', 'IS', 'IS', 'ISL', '352', 'Iceland', NULL, NULL, NULL),
    ('b5ae8b80-08c3-32b2-bb7f-720fe9434baa', 'IT', 'IT', 'ITA', '380', 'Italy', NULL, NULL, NULL),
    ('7a373008-0a3e-3f8a-974b-df8985fa6a5a', 'JE', 'JE', 'JEY', '832', 'Jersey', NULL, NULL, NULL),
    ('7a27652e-c462-3d4c-9d31-1a5ed8cd5d58', 'JM', 'JM', 'JAM', '388', 'Jamaica', NULL, NULL, NULL),
    ('355c1cd7-afbc-3d31-92cf-c999a84f3ce2', 'JO', 'JO', 'JOR', '400', 'Jordan', NULL, NULL, NULL),
    ('ea1a70bc-6e1a-3d83-967e-01e5bac9750d', 'JP', 'JP', 'JPN', '392', 'Japan', NULL, NULL, NULL),
    ('8e8a1be4-c39d-3fbe-8ad9-c01533a2d4b9', 'KE', 'KE', 'KEN', '404', 'Kenya', NULL, NULL, NULL),
    ('dd0b6f79-969e-3d69-b536-6213769c58c9', 'KG', 'KG', 'KGZ', '417', 'Kyrgyzstan', NULL, NULL, NULL),
    ('47183b9b-5844-32fb-aa68-61ecc29f62a4', 'KH', 'KH', 'KHM', '116', 'Cambodia', NULL, NULL, NULL),
    ('bf1ac3cd-f703-3f2b-8193-d21a718b14e7', 'KI', 'KI', 'KIR', '296', 'Kiribati', NULL, NULL, NULL),
    ('aa70c942-4ce7-3c36-9485-1299a0489c38', 'KM', 'KM', 'COM', '174', 'Comoros', NULL, NULL, NULL),
    ('c31257f8-be8c-327b-96f6-d87500024040', 'KN', 'KN', 'KNA', '659', 'Saint Kitts and Nevis', NULL, NULL, NULL),
    ('61066e33-5073-32f5-8cda-51e42a60847f', 'KP', 'KP', 'PRK', '408', 'North Korea', NULL, NULL, NULL),
    ('2e9f3348-4905-39e4-99c1-5f0827a5f6d6', 'KR', 'KR', 'KOR', '410', 'South Korea', NULL, NULL, NULL),
    ('8eac3d59-35b7-3810-a962-c7f6b1ba2ac1', 'KW', 'KW', 'KWT', '414', 'Kuwait', NULL, NULL, NULL),
    ('93d32fa5-193a-3417-8e9e-0171d22e6e8e', 'KY', 'KY', 'CYM', '136', 'Cayman Islands', NULL, NULL, NULL),
    ('2cc6133f-299b-3041-9b5f-30d7c2f36399', 'KZ', 'KZ', 'KAZ', '398', 'Kazakhstan', NULL, NULL, NULL),
    ('ed16aea2-a56b-32a1-b5d4-7c95349ac4e5', 'LA', 'LA', 'LAO', '418', 'Laos', NULL, NULL, NULL),
    ('231f9ec6-a566-35a6-98f4-c7a5af5613da', 'LB', 'LB', 'LBN', '422', 'Lebanon', NULL, NULL, NULL),
    ('1674cc6e-50f7-3b42-b142-9f102dbc114d', 'LC', 'LC', 'LCA', '662', 'Saint Lucia', NULL, NULL, NULL),
    ('75a4bb00-fd5c-310f-9497-9850f34f1062', 'LI', 'LI', 'LIE', '438', 'Liechtenstein', NULL, NULL, NULL),
    ('b6f503dc-189e-355c-80e9-67cd673495d8', 'LK', 'LK', 'LKA', '144', 'Sri Lanka', NULL, NULL, NULL),
    ('645c30a6-8c32-3e57-b596-8b984e17cfa8', 'LR', 'LR', 'LBR', '430', 'Liberia', NULL, NULL, NULL),
    ('8e718404-48ee-3d4b-8426-ed621eb6098e', 'LS', 'LS', 'LSO', '426', 'Lesotho', NULL, NULL, NULL),
    ('63d9873b-963f-32da-862a-c5872fc2b91a', 'LT', 'LT', 'LTU', '440', 'Lithuania', NULL, NULL, NULL),
    ('4e6f2678-dcf8-3096-a4f1-5abf5f3e272a', 'LU', 'LU', 'LUX', '442', 'Luxembourg', NULL, NULL, NULL),
    ('417c7cb7-5375-3e10-9dff-0e81482cc7f0', 'LV', 'LV', 'LVA', '428', 'Latvia', NULL, NULL, NULL),
    ('5bf63c03-a535-3063-9c03-fa4163594f90', 'LY', 'LY', 'LBY', '434', 'Libya', NULL, NULL, NULL),
    ('55ef4514-fbd8-3765-94a2-1da75edc70ac', 'MA', 'MA', 'MAR', '504', 'Morocco', NULL, NULL, NULL),
    ('f8722ab2-29b5-3f86-b9a1-f1c27e78c290', 'MC', 'MC', 'MCO', '492', 'Monaco', NULL, NULL, NULL),
    ('43811ec5-c829-3db2-b9eb-4f60a364729e', 'MD', 'MD', 'MDA', '498', 'Moldova', NULL, NULL, NULL),
    ('d879398b-7d5f-3a2e-8002-8d2210300ac0', 'ME', 'ME', 'MNE', '499', 'Montenegro', NULL, NULL, NULL),
    ('1d58a548-f68e-381f-8d4f-02efdf7ab3f3', 'MF', 'MF', 'MAF', '663', 'Saint Martin (French part)', NULL, NULL, NULL),
    ('35c14a4c-ac2b-31c3-835a-7de88f34364a', 'MG', 'MG', 'MDG', '450', 'Madagascar', NULL, NULL, NULL),
    ('bd84f0ea-9133-3a9f-b600-67de89660977', 'MH', 'MH', 'MHL', '584', 'Marshall Islands', NULL, NULL, NULL),
    ('69be1543-ccdd-379e-8a2a-9179de624833', 'MK', 'MK', 'MKD', '807', 'North Macedonia', NULL, NULL, NULL),
    ('a4ba24c4-b820-3515-a8b0-872fd9960cc7', 'ML', 'ML', 'MLI', '466', 'Mali', NULL, NULL, NULL),
    ('0ab72437-17a3-3bd2-8ae4-e1761a6445b2', 'MM', 'MM', 'MMR', '104', 'Myanmar', NULL, NULL, NULL),
    ('7416572b-e806-3c88-9c81-4a6c7d12a46b', 'MN', 'MN', 'MNG', '496', 'Mongolia', NULL, NULL, NULL),
    ('6a0e516a-9d98-3e5e-a5c5-c06696d5c4e9', 'MO', 'MO', 'MAC', '446', 'Macao', NULL, NULL, NULL),
    ('e006479d-8af2-31ed-b984-f34c46ae6d7b', 'MP', 'MP', 'MNP', '580', 'Northern Mariana Islands', NULL, NULL, NULL),
    ('b82be43a-7fe9-3bb0-a902-f2d41751a954', 'MQ', 'MQ', 'MTQ', '474', 'Martinique', NULL, NULL, NULL),
    ('05dcac2d-5429-3403-8094-e99960b145d2', 'MR', 'MR', 'MRT', '478', 'Mauritania', NULL, NULL, NULL),
    ('4922347a-8b78-3cf5-8106-eba3b0d5e44a', 'MS', 'MS', 'MSR', '500', 'Montserrat', NULL, NULL, NULL),
    ('edaf0ef5-2953-3910-a045-be908261ace5', 'MT', 'MT', 'MLT', '470', 'Malta', NULL, NULL, NULL),
    ('6562afd2-b03a-324a-85d4-b4125b26b370', 'MU', 'MU', 'MUS', '480', 'Mauritius', NULL, NULL, NULL),
    ('421bb240-74f5-39a0-939f-541155bdac85', 'MV', 'MV', 'MDV', '462', 'Maldives', NULL, NULL, NULL),
    ('96da40c2-4ccd-3fb0-9e19-ca72d222d7b2', 'MW', 'MW', 'MWI', '454', 'Malawi', NULL, NULL, NULL),
    ('0fa5f39a-9a97-35bd-ae55-401b534346b3', 'MX', 'MX', 'MEX', '484', 'Mexico', NULL, NULL, NULL),
    ('93873141-ccff-313a-942b-aa1804ea6437', 'MY', 'MY', 'MYS', '458', 'Malaysia', NULL, NULL, NULL),
    ('dbdf1ce3-6302-353e-a017-23d03f453261', 'MZ', 'MZ', 'MOZ', '508', 'Mozambique', NULL, NULL, NULL),
    ('6650bd3b-5731-316b-9da9-290ee5e766e7', 'NA', 'NA', 'NAM', '516', 'Namibia', NULL, NULL, NULL),
    ('40d0b514-0426-3b68-bca8-c0e218cf1c4b', 'NC', 'NC', 'NCL', '540', 'New Caledonia', NULL, NULL, NULL),
    ('468ee192-eed6-3bf3-a809-060328dfa252', 'NE', 'NE', 'NER', '562', 'Niger', NULL, NULL, NULL),
    ('ac4e8f32-7645-3ac5-9df0-a24049949350', 'NF', 'NF', 'NFK', '574', 'Norfolk Island', NULL, NULL, NULL),
    ('c8411308-1198-38ad-8bcc-bd4e06f38b8c', 'NG', 'NG', 'NGA', '566', 'Nigeria', NULL, NULL, NULL),
    ('4e16e86a-cd7b-33e1-8c99-a305125c3f73', 'NI', 'NI', 'NIC', '558', 'Nicaragua', NULL, NULL, NULL),
    ('cb0b3260-b709-3d68-a2dc-ad8924dcaa3c', 'NL', 'NL', 'NLD', '528', 'Netherlands', NULL, NULL, NULL),
    ('3ff8a5b4-0776-3a91-b64c-ddc09ed18de6', 'NO', 'NO', 'NOR', '578', 'Norway', NULL, NULL, NULL),
    ('cec3a594-8a4a-3420-ac90-2e1d678a17a5', 'NP', 'NP', 'NPL', '524', 'Nepal', NULL, NULL, NULL),
    ('63c2dfbe-c373-38d8-8797-a6e58a1f0cc7', 'NR', 'NR', 'NRU', '520', 'Nauru', NULL, NULL, NULL),
    ('aba0de69-bb23-39f3-8931-29497127582e', 'NU', 'NU', 'NIU', '570', 'Niue', NULL, NULL, NULL),
    ('afaac368-c253-335c-8b24-0197a8d94edb', 'NZ', 'NZ', 'NZL', '554', 'New Zealand', NULL, NULL, NULL),
    ('6331b22b-b4c3-3356-95be-6a6cdec68107', 'OM', 'OM', 'OMN', '512', 'Oman', NULL, NULL, NULL),
    ('240eba08-d3a0-3a7a-bd72-61077b706aac', 'PA', 'PA', 'PAN', '591', 'Panama', NULL, NULL, NULL),
    ('4e1b96ce-f4e2-3406-9425-b852a6a10daa', 'PE', 'PE', 'PER', '604', 'Peru', NULL, NULL, NULL),
    ('68964d37-787a-3029-b2ed-306bb5710b64', 'PF', 'PF', 'PYF', '258', 'French Polynesia', NULL, NULL, NULL),
    ('8f305120-89bf-3a6d-b495-391fef34338d', 'PG', 'PG', 'PNG', '598', 'Papua New Guinea', NULL, NULL, NULL),
    ('05b01903-a493-3c75-9542-e15a6160429f', 'PH', 'PH', 'PHL', '608', 'Philippines', NULL, NULL, NULL),
    ('230e26ec-2cf9-3ebf-a39e-07f5fbc45ae1', 'PK', 'PK', 'PAK', '586', 'Pakistan', NULL, NULL, NULL),
    ('2ddce326-a433-3ee5-a8e2-92c7dad4d2c5', 'PL', 'PL', 'POL', '616', 'Poland', NULL, NULL, NULL),
    ('c698e81d-d7c2-3f6a-a630-e39ea6cb6c97', 'PM', 'PM', 'SPM', '666', 'Saint Pierre and Miquelon', NULL, NULL, NULL),
    ('4fd48ff2-e45c-30ff-9660-115fcd9db756', 'PN', 'PN', 'PCN', '612', 'Pitcairn', NULL, NULL, NULL),
    ('b79b8853-a802-31ad-a937-f250299d1588', 'PR', 'PR', 'PRI', '630', 'Puerto Rico', NULL, NULL, NULL),
    ('385d9890-a1bf-3867-b704-64e0f93471b2', 'PS', 'PS', 'PSE', '275', 'Palestine', NULL, NULL, NULL),
    ('f33b9251-a6b6-32ce-ad45-d76cfbb42328', 'PT', 'PT', 'PRT', '620', 'Portugal', NULL, NULL, NULL),
    ('15a388fe-705c-3fb9-91ad-de964089b365', 'PW', 'PW', 'PLW', '585', 'Palau', NULL, NULL, NULL),
    ('886df4e8-a569-3da6-b160-ca7b002e4e09', 'PY', 'PY', 'PRY', '600', 'Paraguay', NULL, NULL, NULL),
    ('258a609c-0b9a-390c-ac30-f15d49f56199', 'QA', 'QA', 'QAT', '634', 'Qatar', NULL, NULL, NULL),
    ('c2256aad-047a-30b4-9e4e-13b4212557f5', 'RE', 'RE', 'REU', '638', 'Réunion', NULL, NULL, NULL),
    ('69dd25f1-17c7-3ffb-945f-1003645ba64b', 'RO', 'RO', 'ROU', '642', 'Romania', NULL, NULL, NULL),
    ('4138cb77-42bd-3ca6-90f8-1bf90635530b', 'RS', 'RS', 'SRB', '688', 'Serbia', NULL, NULL, NULL),
    ('fdbdb72a-06f2-3ee2-9542-3a026843680a', 'RU', 'RU', 'RUS', '643', 'Russia', NULL, NULL, NULL),
    ('297ca54c-a52e-3f32-b66d-005ed874dbcf', 'RW', 'RW', 'RWA', '646', 'Rwanda', NULL, NULL, NULL),
    ('48839666-21e1-318a-b552-a121e8e3cefb', 'SA', 'SA', 'SAU', '682', 'Saudi Arabia', NULL, NULL, NULL),
    ('8107d376-4ffc-3abc-9254-2fcccac7a727', 'SB', 'SB', 'SLB', '090', 'Solomon Islands', NULL, NULL, NULL),
    ('6d18ab30-25ae-39eb-a8e9-6187a64d6604', 'SC', 'SC', 'SYC', '690', 'Seychelles', NULL, NULL, NULL),
    ('c549456c-4447-36b8-b932-8b7c08b8b205', 'SD', 'SD', 'SDN', '729', 'Sudan', NULL, NULL, NULL),
    ('b4ebaa1f-a603-371c-99d5-057020762d48', 'SE', 'SE', 'SWE', '752', 'Sweden', NULL, NULL, NULL),
    ('6bf879b3-b647-3bfc-9d25-6771539da1c6', 'SG', 'SG', 'SGP', '702', 'Singapore', NULL, NULL, NULL),
    ('26c680dc-ab2a-3b32-a40a-c12faa7b6e97', 'SH', 'SH', 'SHN', '654', 'Saint Helena, Ascension and Tristan da Cunha', NULL, NULL, NULL),
    ('7407db2b-1b30-3b36-926d-84559ec26a4a', 'SI', 'SI', 'SVN', '705', 'Slovenia', NULL, NULL, NULL),
    ('dddcc60d-c59c-343f-a5a8-6e0feaa753d5', 'SJ', 'SJ', 'SJM', '744', 'Svalbard and Jan Mayen', NULL, NULL, NULL),
    ('f197b57a-1540-3028-b9c1-062ca09012ea', 'SK', 'SK', 'SVK', '703', 'Slovakia', NULL, NULL, NULL),
    ('a9a5f267-3625-3fc7-b288-e80e5d5339d0', 'SL', 'SL', 'SLE', '694', 'Sierra Leone', NULL, NULL, NULL),
    ('1345e3ac-4700-31c9-98c5-15c393596cb5', 'SM', 'SM', 'SMR', '674', 'San Marino', NULL, NULL, NULL),
    ('da384ed6-440d-3e43-8f4e-d504d4d5d4d3', 'SN', 'SN', 'SEN', '686', 'Senegal', NULL, NULL, NULL),
    ('8582c0af-fe67-33ee-bed5-f3bc7ef9f9cc', 'SO', 'SO', 'SOM', '706', 'Somalia', NULL, NULL, NULL),
    ('a3ca1b9b-8ee5-3eea-9fb0-83fac325528d', 'SR', 'SR', 'SUR', '740', 'Suriname', NULL, NULL, NULL),
    ('1c6f338f-30ed-3661-bd80-8daeb58244c4', 'SS', 'SS', 'SSD', '728', 'South Sudan', NULL, NULL, NULL),
    ('d7ded614-ff5f-30c1-9070-605c0f07fdfc', 'ST', 'ST', 'STP', '678', 'Sao Tome and Principe', NULL, NULL, NULL),
    ('2cfc4b0e-f64e-3e5d-96df-eaa193bf4da4', 'SV', 'SV', 'SLV', '222', 'El Salvador', NULL, NULL, NULL),
    ('3a7cf9b8-2ea2-3783-a0a4-06b63ecacee3', 'SX', 'SX', 'SXM', '534', 'Sint Maarten (Dutch part)', NULL, NULL, NULL),
    ('dcd5ce89-5112-3b03-ab84-fe91da044a6f', 'SY', 'SY', 'SYR', '760', 'Syria', NULL, NULL, NULL),
    ('e0d88a42-e332-3929-a9c3-c1cef707a344', 'SZ', 'SZ', 'SWZ', '748', 'Eswatini', NULL, NULL, NULL),
    ('a4252243-624e-3075-83d8-877c0f9a854e', 'TC', 'TC', 'TCA', '796', 'Turks and Caicos Islands', NULL, NULL, NULL),
    ('ef676331-58f3-33f9-bf7f-3ee05940a4c9', 'TD', 'TD', 'TCD', '148', 'Chad', NULL, NULL, NULL),
    ('223d3f7b-c37b-3182-a942-ec31f60bf44e', 'TF', 'TF', 'ATF', '260', 'French Southern Territories', NULL, NULL, NULL),
    ('6087bc0d-b967-3b7f-adaf-3547112599eb', 'TG', 'TG', 'TGO', '768', 'Togo', NULL, NULL, NULL),
    ('867b4447-2278-3853-b73d-816d9a1894db', 'TH', 'TH', 'THA', '764', 'Thailand', NULL, NULL, NULL),
    ('72a04799-5cf9-3ddf-96e8-f534b76ae05c', 'TJ', 'TJ', 'TJK', '762', 'Tajikistan', NULL, NULL, NULL),
    ('e768fa7b-81b2-3371-be63-cf7d00035061', 'TK', 'TK', 'TKL', '772', 'Tokelau', NULL, NULL, NULL),
    ('16b344d4-4b60-3444-93d6-8a70ab038d0e', 'TL', 'TL', 'TLS', '626', 'Timor-Leste', NULL, NULL, NULL),
    ('52f9dbf5-0b44-3acb-b0e4-9ca85ac1c7e8', 'TM', 'TM', 'TKM', '795', 'Turkmenistan', NULL, NULL, NULL),
    ('1314b8bc-5659-3352-aded-da9f4eed6d9b', 'TN', 'TN', 'TUN', '788', 'Tunisia', NULL, NULL, NULL),
    ('870127d0-1191-3ca5-99e9-e6cc6cb9d0fc', 'TO', 'TO', 'TON', '776', 'Tonga', NULL, NULL, NULL),
    ('0bef44f6-4c12-3b5f-a88e-a898f84cc942', 'TR', 'TR', 'TUR', '792', 'Türkiye', NULL, NULL, NULL),
    ('20d2da2d-81b9-34de-a9f1-878809d7ca5f', 'TT', 'TT', 'TTO', '780', 'Trinidad and Tobago', NULL, NULL, NULL),
    ('cede3f9c-dd09-3bde-ba27-4c80565258dc', 'TV', 'TV', 'TUV', '798', 'Tuvalu', NULL, NULL, NULL),
    ('6a39bd9f-c288-3e11-9e16-f2e25d17e9b6', 'TW', 'TW', 'TWN', '158', 'Taiwan', NULL, NULL, NULL),
    ('a3f5faad-3c27-368d-b812-2619a73f6917', 'TZ', 'TZ', 'TZA', '834', 'Tanzania', NULL, NULL, NULL),
    ('0c9b914a-3265-3fbc-b7b6-f4fa80c0b568', 'UA', 'UA', 'UKR', '804', 'Ukraine', NULL, NULL, NULL),
    ('ecb4a386-86e7-3629-8cde-febaf5335490', 'UG', 'UG', 'UGA', '800', 'Uganda', NULL, NULL, NULL),
    ('951b4ec3-99d2-38c8-9e62-493eacecc4b2', 'UM', 'UM', 'UMI', '581', 'United States Minor Outlying Islands', NULL, NULL, NULL),
    ('acbd65f1-508b-3200-af8c-4bfe556cf2ff', 'US', 'US', 'USA', '840', 'United States', NULL, NULL, NULL),
    ('7894b706-b2b8-3704-9b18-332285563bc8', 'UY', 'UY', 'URY', '858', 'Uruguay', NULL, NULL, NULL),
    ('ff37ca4c-4389-34a9-b871-e3922e8b729f', 'UZ', 'UZ', 'UZB', '860', 'Uzbekistan', NULL, NULL, NULL),
    ('50fdd667-1325-3617-8ffa-b5ad15788fd9', 'VA', 'VA', 'VAT', '336', 'Holy See', NULL, NULL, NULL),
    ('5a0ac869-ace3-3fc2-8b6e-17e9910867e3', 'VC', 'VC', 'VCT', '670', 'Saint Vincent and the Grenadines', NULL, NULL, NULL),
    ('482fcb1e-f85a-3577-929a-23af8fbf7ae2', 'VE', 'VE', 'VEN', '862', 'Venezuela', NULL, NULL, NULL),
    ('3d7cd9ce-0177-35af-b7a5-ba2fef567181', 'VG', 'VG', 'VGB', '092', 'British Virgin Islands', NULL, NULL, NULL),
    ('7b43147d-ed02-3963-8c56-02b2f8ac89d5', 'VI', 'VI', 'VIR', '850', 'United States Virgin Islands', NULL, NULL, NULL),
    ('ebd8740c-1fd7-3b02-9cde-11fef5b9c2d7', 'VN', 'VN', 'VNM', '704', 'Vietnam', NULL, NULL, NULL),
    ('acbb5e1d-facc-3680-82ba-b26d00b1724b', 'VU', 'VU', 'VUT', '548', 'Vanuatu', NULL, NULL, NULL),
    ('0a5419a8-026f-3a03-8616-bb176177c51e', 'WF', 'WF', 'WLF', '876', 'Wallis and Futuna', NULL, NULL, NULL),
    ('752e3843-07ca-374b-83c5-84533e3dd7ce', 'WS', 'WS', 'WSM', '882', 'Samoa', NULL, NULL, NULL),
    ('eb4cf292-c6dd-39d5-8325-e8f664df03e7', 'YE', 'YE', 'YEM', '887', 'Yemen', NULL, NULL, NULL),
    ('5aedc044-979a-3b89-a2c9-b4626fb9ad7d', 'YT', 'YT', 'MYT', '175', 'Mayotte', NULL, NULL, NULL),
    ('ccd3b655-fb30-39e3-864d-f1b101123fbd', 'ZA', 'ZA', 'ZAF', '710', 'South Africa', NULL, NULL, NULL),
    ('b1689297-7f8d-3045-b781-c806b423427e', 'ZM', 'ZM', 'ZMB', '894', 'Zambia', NULL, NULL, NULL),
    ('62dcb398-d20b-378e-ae29-edf925f689d1', 'ZW', 'ZW', 'ZWE', '716', 'Zimbabwe', NULL, NULL, NULL),
    ('f107fd99-1188-32da-a3f0-5ed12738dd39', 'XK', NULL, 'XKX', NULL, 'Kosovo', NULL, NULL, NULL),
    ('0cbfee4f-6390-37a6-a90a-6d319294bc08', 'DDDE', NULL, 'DDR', NULL, 'German Democratic Republic', '1949-10-07', '1990-10-02', 'DE'),
    ('fd1bb701-b4cc-36a6-8e5b-ea59a1fb9727', 'SUHH', NULL, 'SUN', NULL, 'Soviet Union', '1922-12-30', '1991-12-25', 'RU'),
    ('43e18048-6ba7-3c64-8c9a-291bd26479f9', 'YUCS', NULL, 'YUG', NULL, 'Yugoslavia', '1918-12-01', '2003-02-03', 'CSXX'),
    ('f708b288-bc91-3f44-aa1f-53518239da34', 'CSXX', NULL, 'SCG', NULL, 'Serbia and Montenegro', '2003-02-04', '2006-06-02', 'RS'),
    ('8a3309f7-66e0-3c20-9315-b562c6441ac0', 'CSHH', NULL, 'CSK', NULL, 'Czechoslovakia', '1918-10-28', '1992-12-31', NULL),
    ('cbbea4e1-8b46-3297-933c-f6cd5c056d61', 'ANHH', NULL, 'ANT', NULL, 'Netherlands Antilles', '1954-12-15', '2010-10-09', NULL),
    ('3d72158e-23c0-3a45-be63-a80d08e8552a', 'YDYE', NULL, 'YMD', NULL, 'Yemen, People''s Democratic Republic of', '1967-11-30', '1990-05-21', 'YE'),
    ('3cb55a36-6208-37e4-983e-e20a25b6a135', 'SNAT', NULL, NULL, NULL, 'Supranational', NULL, NULL, NULL);

-- Countries that exist already, those of the import first.
UPDATE tmpCountries t SET id = (
    SELECT c.pkfkInstrumentID FROM tblCountries c JOIN tblInstruments i ON i.pkInstrumentID = c.pkfkInstrumentID
    WHERE i.fldUUID = t.uuid OR c.fldISOCode = t.iso
    ORDER BY i.fldUUID = t.uuid DESC, c.pkfkInstrumentID LIMIT 1);

INSERT INTO tblInstruments (fldUUID, fkInstrumentTypeID, fldDescription, fldOrigin, fldStatus)
SELECT uuid, 2, name, 'local', 'active' FROM tmpCountries WHERE id IS NULL ORDER BY length(code), code;

INSERT INTO tblCountries (pkfkInstrumentID, fldISOCode, fldExistsFrom, fldExistsTo)
SELECT i.pkInstrumentID, t.iso, t.existsFrom, t.existsTo FROM tmpCountries t
JOIN tblInstruments i ON i.fldUUID = t.uuid WHERE t.id IS NULL;

UPDATE tmpCountries t JOIN tblInstruments i ON i.fldUUID = t.uuid SET t.id = i.pkInstrumentID WHERE t.id IS NULL;

UPDATE tblCountries c JOIN tmpCountries t ON t.id = c.pkfkInstrumentID
SET c.fldCountryCode = t.code, c.fldCountryCode3 = t.code3, c.fldISONumeric = t.isoNumeric,
    c.fldCountryKind = if(t.code = 'SNAT', 'supranational', 'country');

UPDATE tblCountries c
JOIN tmpCountries t ON t.id = c.pkfkInstrumentID
JOIN tblCountries s ON s.fldCountryCode = t.successor
SET c.fkSuccessorID = s.pkfkInstrumentID;

DROP TEMPORARY TABLE tmpCountries;

-- Groups

CREATE TEMPORARY TABLE tmpGroups (
    uuid UUID NOT NULL,
    code VARCHAR(32) COLLATE utf8mb4_bin NOT NULL PRIMARY KEY,
    kind VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    name VARCHAR(256) NOT NULL,
    definition TEXT NULL
);

INSERT INTO tmpGroups (uuid, code, kind, name, definition) VALUES
    ('96e100e8-1e6b-3d19-9356-e4468a073566', 'AFRICA', 'continent', 'Africa', 'UN M49 002'),
    ('43669ee4-e0b2-3e7d-a328-4d5c2ce86842', 'AMERICAS', 'continent', 'Americas', 'UN M49 019'),
    ('b913ab42-b3d9-305d-af61-26b35fe48baf', 'ANTARCTICA', 'continent', 'Antarctica (continent)', 'UN M49 has no region for Antarctica'),
    ('92db8423-b85c-3a86-a3e6-ed201f051786', 'ASIA', 'continent', 'Asia', 'UN M49 142'),
    ('87de0d75-982d-374e-9cf9-466d618125d6', 'EUROPE', 'continent', 'Europe', 'UN M49 150'),
    ('187ba656-92c8-3073-bb2e-066258a61687', 'OCEANIA', 'continent', 'Oceania', 'UN M49 009'),
    ('6fbbb2c3-6e97-3971-86e5-a08cf7eb4671', 'AUSTRALIA_AND_NEW_ZEALAND', 'region', 'Australia and New Zealand', 'UN M49 053'),
    ('c05d0eca-091b-3605-8c96-739a3459433c', 'CARIBBEAN', 'region', 'Caribbean', 'UN M49 029'),
    ('e388cb2c-8031-3478-a01b-7ef64c7bbc1c', 'CENTRAL_AMERICA', 'region', 'Central America', 'UN M49 013'),
    ('8a275c33-65b1-3b53-be74-038a7754d813', 'CENTRAL_ASIA', 'region', 'Central Asia', 'UN M49 143'),
    ('215c5728-085a-3388-8690-9a66308bab41', 'EASTERN_AFRICA', 'region', 'Eastern Africa', 'UN M49 014'),
    ('a8cd84e0-31e7-3554-8aa0-88178def5dbe', 'EASTERN_ASIA', 'region', 'Eastern Asia', 'UN M49 030'),
    ('afa61ffb-6033-31a7-b1d9-092783b8431b', 'EASTERN_EUROPE', 'region', 'Eastern Europe', 'UN M49 151'),
    ('e3d4af79-95cf-3289-808f-f5705ff09b15', 'MELANESIA', 'region', 'Melanesia', 'UN M49 054'),
    ('5693602e-87bb-3586-a806-2f15b2c7ff3b', 'MICRONESIA', 'region', 'Micronesia', 'UN M49 057'),
    ('0d9aad2f-b120-3033-847f-8eb1e031d746', 'MIDDLE_AFRICA', 'region', 'Middle Africa', 'UN M49 017'),
    ('28e2c72e-af75-3a22-9e80-6940081a0ffb', 'NORTHERN_AFRICA', 'region', 'Northern Africa', 'UN M49 015'),
    ('c7fd7bbf-d4a0-34f7-93df-e0045c5c615c', 'NORTHERN_AMERICA', 'region', 'Northern America', 'UN M49 021'),
    ('86d2fa29-85a0-330f-8789-6eccdce65e43', 'NORTHERN_EUROPE', 'region', 'Northern Europe', 'UN M49 154'),
    ('154cc9d6-0899-3077-b2dd-6959d96f9172', 'POLYNESIA', 'region', 'Polynesia', 'UN M49 061'),
    ('0a26ce13-019d-32e3-a59b-a66f207c1008', 'SOUTH_AMERICA', 'region', 'South America', 'UN M49 005'),
    ('6c42e17a-e23d-3b11-8932-91aa5504352d', 'SOUTH_EASTERN_ASIA', 'region', 'South-eastern Asia', 'UN M49 035'),
    ('25124cae-2085-33b8-ac30-602ed2d7ec59', 'SOUTHERN_AFRICA', 'region', 'Southern Africa', 'UN M49 018'),
    ('c79f880d-e500-3495-9097-536da9f35699', 'SOUTHERN_ASIA', 'region', 'Southern Asia', 'UN M49 034'),
    ('ea296fb8-4066-366e-9116-f0db53e783fb', 'SOUTHERN_EUROPE', 'region', 'Southern Europe', 'UN M49 039'),
    ('26b57c6f-9ccc-36f2-a223-9601bf3db026', 'WESTERN_AFRICA', 'region', 'Western Africa', 'UN M49 011'),
    ('42a07c64-feb2-386d-9a65-b789673e05ce', 'WESTERN_ASIA', 'region', 'Western Asia', 'UN M49 145'),
    ('145cd263-61e7-3426-be58-ad0c019e022c', 'WESTERN_EUROPE', 'region', 'Western Europe', 'UN M49 155'),
    ('cdea3dda-4af0-340a-9c67-45bd2c915e57', 'EU', 'organisation', 'European Union, member states', 'Member states of the European Economic Community from 1958, of the European Union from 1993. Territories with a code of their own are not listed'),
    ('0a8bd353-2a04-3db1-afbf-4b9ea55e92ca', 'EURO_AREA', 'currencyArea', 'Euro area, member states', 'EU member states whose currency is the euro. Territories with a code of their own are not listed'),
    ('be8b5811-e723-37e6-86fc-86888756d6b6', 'G7', 'organisation', 'G7', 'From the first summit with the country. The EU takes part, but is not a member');

INSERT INTO tblInstruments (fldUUID, fkInstrumentTypeID, fldDescription, fldOrigin, fldStatus)
SELECT uuid, 4, name, 'local', 'active' FROM tmpGroups ORDER BY kind, code;

INSERT INTO tblCountryGroups (pkfkInstrumentID, fldGroupCode, fldGroupKind, fldDefinition)
SELECT i.pkInstrumentID, t.code, t.kind, t.definition FROM tmpGroups t JOIN tblInstruments i ON i.fldUUID = t.uuid;

DROP TEMPORARY TABLE tmpGroups;

-- Continents and regions of UN M49. It lacks Taiwan, Kosovo and the historical
-- countries, which were added here. The latter have no region.

CREATE TEMPORARY TABLE tmpGeography (
    code VARCHAR(32) COLLATE utf8mb4_bin NOT NULL PRIMARY KEY,
    members TEXT COLLATE utf8mb4_bin NOT NULL
);

INSERT INTO tmpGeography (code, members) VALUES
    ('AFRICA', 'AO,BF,BI,BJ,BW,CD,CF,CG,CI,CM,CV,DJ,DZ,EG,EH,ER,ET,GA,GH,GM,GN,GQ,GW,IO,KE,KM,LR,LS,LY,MA,MG,ML,MR,MU,MW,MZ,NA,NE,NG,RE,RW,SC,SD,SH,SL,SN,SO,SS,ST,SZ,TD,TF,TG,TN,TZ,UG,YT,ZA,ZM,ZW'),
    ('AMERICAS', 'AG,AI,ANHH,AR,AW,BB,BL,BM,BO,BQ,BR,BS,BV,BZ,CA,CL,CO,CR,CU,CW,DM,DO,EC,FK,GD,GF,GL,GP,GS,GT,GY,HN,HT,JM,KN,KY,LC,MF,MQ,MS,MX,NI,PA,PE,PM,PR,PY,SR,SV,SX,TC,TT,US,UY,VC,VE,VG,VI'),
    ('ANTARCTICA', 'AQ'),
    ('ASIA', 'AE,AF,AM,AZ,BD,BH,BN,BT,CN,CY,GE,HK,ID,IL,IN,IQ,IR,JO,JP,KG,KH,KP,KR,KW,KZ,LA,LB,LK,MM,MN,MO,MV,MY,NP,OM,PH,PK,PS,QA,SA,SG,SY,TH,TJ,TL,TM,TR,TW,UZ,VN,YDYE,YE'),
    ('EUROPE', 'AD,AL,AT,AX,BA,BE,BG,BY,CH,CSHH,CSXX,CZ,DDDE,DE,DK,EE,ES,FI,FO,FR,GB,GG,GI,GR,HR,HU,IE,IM,IS,IT,JE,LI,LT,LU,LV,MC,MD,ME,MK,MT,NL,NO,PL,PT,RO,RS,RU,SE,SI,SJ,SK,SM,SUHH,UA,VA,XK,YUCS'),
    ('OCEANIA', 'AS,AU,CC,CK,CX,FJ,FM,GU,HM,KI,MH,MP,NC,NF,NR,NU,NZ,PF,PG,PN,PW,SB,TK,TO,TV,UM,VU,WF,WS'),
    ('AUSTRALIA_AND_NEW_ZEALAND', 'AU,CC,CX,HM,NF,NZ'),
    ('CARIBBEAN', 'AG,AI,AW,BB,BL,BQ,BS,CU,CW,DM,DO,GD,GP,HT,JM,KN,KY,LC,MF,MQ,MS,PR,SX,TC,TT,VC,VG,VI'),
    ('CENTRAL_AMERICA', 'BZ,CR,GT,HN,MX,NI,PA,SV'),
    ('CENTRAL_ASIA', 'KG,KZ,TJ,TM,UZ'),
    ('EASTERN_AFRICA', 'BI,DJ,ER,ET,IO,KE,KM,MG,MU,MW,MZ,RE,RW,SC,SO,SS,TF,TZ,UG,YT,ZM,ZW'),
    ('EASTERN_ASIA', 'CN,HK,JP,KP,KR,MN,MO,TW'),
    ('EASTERN_EUROPE', 'BG,BY,CZ,HU,MD,PL,RO,RU,SK,UA'),
    ('MELANESIA', 'FJ,NC,PG,SB,VU'),
    ('MICRONESIA', 'FM,GU,KI,MH,MP,NR,PW,UM'),
    ('MIDDLE_AFRICA', 'AO,CD,CF,CG,CM,GA,GQ,ST,TD'),
    ('NORTHERN_AFRICA', 'DZ,EG,EH,LY,MA,SD,TN'),
    ('NORTHERN_AMERICA', 'BM,CA,GL,PM,US'),
    ('NORTHERN_EUROPE', 'AX,DK,EE,FI,FO,GB,GG,IE,IM,IS,JE,LT,LV,NO,SE,SJ'),
    ('POLYNESIA', 'AS,CK,NU,PF,PN,TK,TO,TV,WF,WS'),
    ('SOUTH_AMERICA', 'AR,BO,BR,BV,CL,CO,EC,FK,GF,GS,GY,PE,PY,SR,UY,VE'),
    ('SOUTH_EASTERN_ASIA', 'BN,ID,KH,LA,MM,MY,PH,SG,TH,TL,VN'),
    ('SOUTHERN_AFRICA', 'BW,LS,NA,SZ,ZA'),
    ('SOUTHERN_ASIA', 'AF,BD,BT,IN,IR,LK,MV,NP,PK'),
    ('SOUTHERN_EUROPE', 'AD,AL,BA,ES,GI,GR,HR,IT,ME,MK,MT,PT,RS,SI,SM,VA,XK'),
    ('WESTERN_AFRICA', 'BF,BJ,CI,CV,GH,GM,GN,GW,LR,ML,MR,NE,NG,SH,SL,SN,TG'),
    ('WESTERN_ASIA', 'AE,AM,AZ,BH,CY,GE,IL,IQ,JO,KW,LB,OM,PS,QA,SA,SY,TR,YE'),
    ('WESTERN_EUROPE', 'AT,BE,CH,DE,FR,LI,LU,MC,NL');

INSERT INTO tblCountryGroupMembers (pkfkGroupID, pkfkCountryID, pkStartDate)
SELECT g.pkfkInstrumentID, c.pkfkInstrumentID, '1000-01-01' FROM tmpGeography t
JOIN tblCountryGroups g ON g.fldGroupCode = t.code
JOIN tblCountries c ON find_in_set(c.fldCountryCode, t.members) > 0;

DROP TEMPORARY TABLE tmpGeography;

-- Groups with members that change

CREATE TEMPORARY TABLE tmpMembers (
    groupCode VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    country VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    startDate DATE NOT NULL,
    endDate DATE NULL
);

INSERT INTO tmpMembers (groupCode, country, startDate, endDate) VALUES
    ('EU', 'BE', '1958-01-01', NULL),
    ('EU', 'DE', '1958-01-01', NULL),
    ('EU', 'FR', '1958-01-01', NULL),
    ('EU', 'IT', '1958-01-01', NULL),
    ('EU', 'LU', '1958-01-01', NULL),
    ('EU', 'NL', '1958-01-01', NULL),
    ('EU', 'DK', '1973-01-01', NULL),
    ('EU', 'GB', '1973-01-01', '2020-01-31'),
    ('EU', 'IE', '1973-01-01', NULL),
    ('EU', 'GR', '1981-01-01', NULL),
    ('EU', 'ES', '1986-01-01', NULL),
    ('EU', 'PT', '1986-01-01', NULL),
    ('EU', 'AT', '1995-01-01', NULL),
    ('EU', 'FI', '1995-01-01', NULL),
    ('EU', 'SE', '1995-01-01', NULL),
    ('EU', 'CY', '2004-05-01', NULL),
    ('EU', 'CZ', '2004-05-01', NULL),
    ('EU', 'EE', '2004-05-01', NULL),
    ('EU', 'HU', '2004-05-01', NULL),
    ('EU', 'LT', '2004-05-01', NULL),
    ('EU', 'LV', '2004-05-01', NULL),
    ('EU', 'MT', '2004-05-01', NULL),
    ('EU', 'PL', '2004-05-01', NULL),
    ('EU', 'SI', '2004-05-01', NULL),
    ('EU', 'SK', '2004-05-01', NULL),
    ('EU', 'BG', '2007-01-01', NULL),
    ('EU', 'RO', '2007-01-01', NULL),
    ('EU', 'HR', '2013-07-01', NULL),
    ('EURO_AREA', 'AT', '1999-01-01', NULL),
    ('EURO_AREA', 'BE', '1999-01-01', NULL),
    ('EURO_AREA', 'DE', '1999-01-01', NULL),
    ('EURO_AREA', 'ES', '1999-01-01', NULL),
    ('EURO_AREA', 'FI', '1999-01-01', NULL),
    ('EURO_AREA', 'FR', '1999-01-01', NULL),
    ('EURO_AREA', 'IE', '1999-01-01', NULL),
    ('EURO_AREA', 'IT', '1999-01-01', NULL),
    ('EURO_AREA', 'LU', '1999-01-01', NULL),
    ('EURO_AREA', 'NL', '1999-01-01', NULL),
    ('EURO_AREA', 'PT', '1999-01-01', NULL),
    ('EURO_AREA', 'GR', '2001-01-01', NULL),
    ('EURO_AREA', 'SI', '2007-01-01', NULL),
    ('EURO_AREA', 'CY', '2008-01-01', NULL),
    ('EURO_AREA', 'MT', '2008-01-01', NULL),
    ('EURO_AREA', 'SK', '2009-01-01', NULL),
    ('EURO_AREA', 'EE', '2011-01-01', NULL),
    ('EURO_AREA', 'LV', '2014-01-01', NULL),
    ('EURO_AREA', 'LT', '2015-01-01', NULL),
    ('EURO_AREA', 'HR', '2023-01-01', NULL),
    ('EURO_AREA', 'BG', '2026-01-01', NULL),
    ('G7', 'DE', '1975-11-15', NULL),
    ('G7', 'FR', '1975-11-15', NULL),
    ('G7', 'GB', '1975-11-15', NULL),
    ('G7', 'IT', '1975-11-15', NULL),
    ('G7', 'JP', '1975-11-15', NULL),
    ('G7', 'US', '1975-11-15', NULL),
    ('G7', 'CA', '1976-06-27', NULL);

INSERT INTO tblCountryGroupMembers (pkfkGroupID, pkfkCountryID, pkStartDate, fldEndDate)
SELECT g.pkfkInstrumentID, c.pkfkInstrumentID, t.startDate, t.endDate FROM tmpMembers t
JOIN tblCountryGroups g ON g.fldGroupCode = t.groupCode
JOIN tblCountries c ON c.fldCountryCode = t.country;

DROP TEMPORARY TABLE tmpMembers;

-- Last statement: any other version means that the upgrade was not completed.
UPDATE tblVersions SET fldMinorVersion = 9 WHERE pkSchemaName = 'static';
