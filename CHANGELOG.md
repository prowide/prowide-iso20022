# Prowide ISO 20022 - CHANGELOG

### 10.4.5 - December 2026
  * (PWUS-40) Feat: `AbstractMX.fromJson(String, List<MxJsonProblem>)` reports invalid codes, unknown properties and invalid values instead of silently dropping them
  * Fix: NullPointerException in `AbstractMX.fromJson` and `fromJsonV9` (since 10.3.9) on a list with a null item or invalid code; the item is now skipped
  * Fix: `AbstractMX.parse` and `MxParseUtils.identifyMessage` detect AppHdr and Document namespaces declared on an enclosing element (e.g. an envelope), and parse the header with its own version
  * Feat: `MxSwiftMessage` sets the sub-type from the header business service; `DefaultMxMetadataStrategy.setClearingMemberIdentification` opts in to clearing member ids (with scheme) as sender and receiver when the header has no BIC
  * Feat: `MxSwiftMessage.fromJson` takes created by and updated by from the status trail
  * Perf: `AbstractMX` JSON conversions (`toJson`, `fromJson` and their V9 variants) reuse shared Gson instances, about 9x faster on small messages
  * Updated pw-swift-core dependency from SRU2026-10.4.5 to SRU2026-10.4.6 and commons-lang3 from 3.21.0 to 3.22.0

### 10.4.4 - November 2026
  * (PW-3610) Feat: XML serialization now accepts `xsd:any` content (e.g. `SplmtryData/Envlp`, AppHdr `Sgntr`) given as the raw XML string of `toJson()`, as left when the JSON is read without `fromJson()`
  * (PW-3591) Fix: supplementary data and signatures (xs:any content) declaring their own namespaces or namespaced attributes now serialize to valid XML, and a checksum that cannot be computed no longer fails the MxSwiftMessage parsing
  * (PW-3591) Fix: the message checksums used for duplicate detection now include element attributes such as Ccy, so messages differing only in an attribute are no longer duplicates; checksums computed by earlier versions do not match
  * Fix: `MaxPrcgDt` (SRU2026 `JulianDate` type) in `Context26` and `Context27` is now mapped to `java.time.LocalDate` instead of `XMLGregorianCalendar`, consistent with the rest of the model; code using `getMaxPrcgDt()`/`setMaxPrcgDt()` must be adapted
  * Fix: a JAXB context set in the read or write configuration applies to the Document only, the AppHdr is parsed and written with its own context instead of being silently left out
  * Fix: the default `JaxbContextCacheImpl` builds each context once when several threads request the same message class at the same time, instead of once per thread
  * Fix: the AppHdr `xml()` and `element()` serialization of every header version takes its JAXB context from the `JaxbContextLoader`, so a configured context cache is reused instead of creating a new context on every call
  * Perf: MxSwiftMessage parses the AppHdr once per message instead of three times and hands a model-built message to the metadata strategy without re-serializing it; an AppHdr without namespace is now found when the XML declaration is invalid
  * Perf: MX checksums and metadata are computed from the message model without re-serializing and re-parsing the XML; multi-line text values that a parsing defect left out of the checksums now count, so those checksums change
  * Updated pw-swift-core dependency from SRU2026-10.4.0 to SRU2026-10.4.5, commons-lang3 from 3.20.0 to 3.21.0 and gson from 2.14.0 to 2.15.0

  Upgrade note: the MX checksums used for duplicate detection now include element attributes and multi-line text, so the values this version computes differ from those stored by earlier versions for most messages.
  A message stored before the upgrade and received again after it is not detected as a duplicate; detection among messages processed by this version is not affected.
  A subclass of the default metadata strategy overriding `canonicalizeXml` keeps its own canonical form and is not affected.

  SRU2026 note: the SRU2026 model was released ahead of this line as SRU2025-10.4.0, for the market infrastructures and clearings that adopt the SWIFT Standards release 2026 in November 2026, such as Target2. That line keeps the SRU2025 Prowide Core dependency and deprecation schedule, and remains the version to use in production until 12 June 2027.
  This SRU2026 line is the distribution for the general SWIFT go-live on 12 June 2027, with the SRU2026 Prowide Core dependency and deprecation schedule. This version carries the same functional changes as SRU2025-10.4.1, plus the AppHdr parsing performance change also included in SRU2025-10.4.2.
  The message versions introduced by the SWIFT Standards release 2026 are valid on SWIFT only for the market infrastructures adopting them in November 2026; all other SWIFT traffic must keep using SRU2025 message versions until 12 June 2027.

### 10.4.3 - September 2026
  * (PW-3405) Feat: Configurable fallback zone for date time and time elements without offset (new adapter constructors and TypeAdaptersConfiguration.withFallbackZone); time elements now resolve the daylight-saving aware offset

### 10.4.2 - July 2026
  * (PW-3251) Feat: lenient parsing of file-format (FileAct) payloads with sibling `AppHdr` and `Document` root elements or undeclared namespace prefixes, applied consistently across all parsing entry points without copying the payload
  * (PW-3251) `MxParseUtils.identifyMessage` now returns an empty Optional on blank input instead of throwing an IllegalArgumentException
  * (PW-3251) Added `MxParseUtils.needsNormalization` to check whether a payload needs lenient normalization without materializing the normalized content, for callers that only need the boolean outcome (e.g. file format detection)
  * Feat: `xsd:any` wildcard content (e.g. `SplmtryData/Envlp`, signature envelopes) is no longer dropped on parse; it is captured as an `org.w3c.dom.Element` with namespaces preserved (GH-39, GH-43)
  * Fix: `toJson()` now serializes `@XmlAnyElement` wildcard content as raw XML instead of an empty `{}`, and `fromJson()` restores it back to a DOM Element (round-trippable)

### 10.4.1 - June 2026
  * Feat: `xsd:any` wildcard content (e.g. `SplmtryData/Envlp`, signature envelopes) is no longer dropped on parse; it is captured as an `org.w3c.dom.Element` with namespaces preserved (GH-39, GH-43)
  * Fix: `toJson()` now serializes `@XmlAnyElement` wildcard content as raw XML instead of an empty `{}`, and `fromJson()` restores it back to a DOM Element (round-trippable)

### 10.4.0 - May 2026
  * SWIFT Standard release update 2026 (planned for 14 November 2026, postponed by Swift and revised in 10.4.4)
  * Yearly revision of deprecation phase (see https://dev.prowidesoftware.com/SRU2024/getting-started/deprecation/)

### 10.3.8 - May 2026
  * (PW-3202) Fix: removed spurious `Error propagating pending prefix mapping` warnings when parsing regular ISO 20022 Documents wrapped in an SNL-like envelope
  * (PW-3185) `MxSwiftMessage.toJson()` now uses 1-based months (January=1) for Calendar fields and emits a `schemaVersion` marker. `fromJson()` reads both new and legacy (0-based) payloads transparently.
  * Updated gson from 2.13.2 to 2.14.0

### 10.3.7 - April 2026
  * (PW-3207) Fix: update semt.044.001.01 model from draft4 to draft5

### 10.3.6 - April 2026
  * (PW-3133) Feat: Added `useZuluCreationDateTime` flag on `BusinessAppHdrV01`..`V04` to marshal `CreDt` with "Z" timezone (default true on V01)

### 10.3.5 - March 2026
  * (PW-3123) Feat: MX duplicate detection via `checksum()` and `checksumBody()` with XML canonicalization in `DefaultMxMetadataStrategy`
  * Feat: Added `MxNode.getLocalName()` getter for XML node name access
  * Feat: Added 12 new semt message types; semt.025 through semt.034, semt.040, semt.044 (T2 drafts)
  * Feat: Added supl.021.001.01 message type
  * Feat: Added 6 new message versions of xsys messages (few model dictionary classes renamed in consequence)

### 10.3.4 - January 2026
  * (PW-2371) Feat: `MxSwiftMessage` now automatically extracts and persists UETR from MX messages during parsing
  * Update gson dependency from 2.13.1 to 2.13.2
  * Update jaxb dependency from com.sun.xml.bind:jaxb-impl:4.0.5 to 4.0.6
  * Update commons-lang3 dependency from 3.17.0 to 3.20.0

### 10.3.3 - November 2025
  * (PW-2895) Fix namespace prefix handling for custom envelope types in XML serialization
  * (PW-2731) Enhanced camt.057 amount extraction to fallback to Itm/Amt when TtlAmt is not present
  * (GH-174) Fix: MinimumEscapeHandler duplicating quote characters in non-attribute contexts
  * (GH-168) Fix: MX parsing error when AppHdr appears before Document element in xsys messages
  * (GH-165) Added MxParseUtils.parseElement to parse standalone JAXB elements like SwIntWaitResponse from non-standard wrapper structures

### 10.3.2 - October 2025
  * (PW-2810) Fix: ISODateTime fractional seconds losing trailing zeros during XML serialization, milliseconds now padded to exactly 3 digits.

### 10.3.1 - September 2025
  * (PW-2637) Fix: do not consider copy duplicate flag (CpyDplct) in app header to mark the header a duplicate
  * Feat: Enhanced the `MxParseUtils` to be lenient when the XML declaration has empty or invalid version attribute

#### 10.3.0 - May 2025
  * SWIFT Standard release update 2025 (live 22 November 2025)
  * Yearly revision of deprecation phase (see https://dev.prowidesoftware.com/SRU2024/getting-started/deprecation/)
  * Dependency update: commons-lang3 -> 3.17.0
  * Dependency update: gson -> 2.13.1

#### 10.2.7 - April 2025
  * Enhanced the MX parser log verbosity when parsing malformed content
  * Added new logic to MxNode to removing all leaves with empty attributes and empty content

#### 10.2.6 - January 2025
  * Changed the `MxParseUtils` findByTags and findByPath methods to return the element values instead of the XML stream object

#### 10.2.5 - January 2025
  * (PW-2113) `MxParseUtils` added a method to extract the enclosed MT from a multi-format MX message
  * (PW-2113) `MxParseUtils` added methods to extract comments from XML string
  * Added new SettlementInfo class, and added MxParseUtils#getSettlementInfo to extract it from a raw MX message.
  * Moved and enhanced the MxSwiftMessage#findElement to support multiple element's path
  * Update apache-commons-lang3 from 3.14.0 to 3.17.0 fixing derived apache-text dependency vulnerabilities
  * Gradle wrapper update to 8.12

#### 10.2.4 - November 2024
  * (GH-118) Added `toJsonV9` and `fromJsonV9` in the `AbstractMX` to handle retro-compatibility with Java 8 DateTime elements in JSON serialization

#### 10.2.3 - August 2024

#### 10.2.2 - August 2024
  * (PW-1947) Updated MX model with latest SWIFT SRU2024 schema update, including new messages such as trck.001.001.03
  * (PW-1933) Fix backward compatibility issue on DateTime fields when doing JSON to model conversion (thanks @elominp)
  * (PW-1875) Fixed the `ZuluDateTimeAdapter` to convert the datetime to UTC offset if needed
  * Add support for Business Application Header version head.001.001.04

#### 10.2.1 - June 2024
  * Enhanced the AppHdrFactory to honor the business service set in the parameter MxId
  * Enhanced the MxParseUtils#identifyMessage to set the business service in the MxId when present

#### 10.2.0 - May 2024
  * SWIFT Standard release update 2024 (live 16 November 2024)
  * Yearly revision of deprecation phase (see https://dev.prowidesoftware.com/SRU2024/getting-started/deprecation/)
  * Added message categories for File Management (cafm), Fraud Reporting and Disposition (cafm), Network Management (canm), and Settlement Reporting (casr)
  * Add support in the MxWriteConfiguration to use standard envelopes for SWIFT and ISO 20022
  * Changed the default Document prefix to the message category; "camt", "pacs", etc...
  * Enhanced MxId with optional and transient businessService field to act as a message type discriminator
  * Dependency update: commons-lang3 -> 3.14.0
  * Dependency update: gson -> 2.11.0

#### 10.1.6 - May 2024
  * (PW-1875) Changed the BusinessApplicationHeaderV01 marshaller to always use Zulu timezone with "Z" indicator

#### 10.1.5 - April 2024
  * Update jaxb dependency from com.sun.xml.bind:jaxb-impl:4.0.2 to 4.0.5 containing several jaxb bugfixes

#### 10.1.4 - January 2024
  * Enhanced the identifier extraction of the MxSwiftMessage to use the AppHdr when the Document namespace is missing
  * Enhanced the generic AbstractMX#parse to detect the message type from the AppHdr when the Document namespace is missing
  * Added default metadata extraction implementation for pacs and camt amounts and value dates
  * Added default methods for sender, receiver, and identifier extraction to the MxSwiftMessage.
  * Replaced the DistinguishedName parse logic with proprietary util class from the Prowide Core library

#### 10.1.3 - August 2023
  * (PW-1566) Fixed manipulation of nanoseconds in the OffsetTime and OffsetDateTime adapters
  * Enhanced metadata extraction for xsys messages getting sender/receiver BICs from the RequestHeader element
  * Make the message metadata extraction lenient, by fixing the XML instruction of the payload when it contains invalid case

#### 10.1.2 - August 2023
  * Added new utility class SupplementaryDataUtils to facilitate "SplmtryData" extraction from MX messages

#### 10.1.1 - July 2023
  * (PW-1392) Fixed the default escape handler when serializing model objects into XML, that was duplicated quote characters in the output

#### 10.1.0 - June 2023
  * Migration to Java 11
  * Migration to Jakarta EE 10
  * XmlGregorianCalendar was replaced model-wide by the new java.time classes
  * Fixed AppHdrFactory creation to use UTC in the header default creation date time
  * Fixed the business application header V01 serialization to use Zulu time indicator instead of +00:00 offset

#### 9.4.0 - May 2023
  * SWIFT Standard release update 2023 (live 19 November 2023)
  * Yearly revision of deprecation phase (see https://dev.prowidesoftware.com/SRU2022/getting-started/deprecation/)

#### 9.3.6 - March 2023
  * (GH-74) Added a parameter in the MxWriteParams to define a custom indentation string to use when marshalling into XML

#### 9.3.5 - January 2023
  * Added an optional way to pass a JaxbContext instance to the parse and write methods

#### 9.3.4 - November 2022
  * (GH-63) Added message type versions in categories: acmt, admi, auth, caaa, camt, catm, fxtr, pacs, reda, seev, semt, sese, setr, supl and trck
  * Added new business process and messages for: caad, cafc, cain, casp
  * Removed obsolete trea (treasury) message types
  * Added model and support for the BusinessApplicationHeaderV03

#### 9.3.3 - October 2022
  * (PW-1082) Added support in the JaxbContextCache and its default implementation to create the context without the classes parameter

#### 9.3.2 - August 2022
  * (PW-922) Added a parameter in the MxReadParams used by the AbstractMX#parse to control the log verbosity when parsing unrecognized messages

#### 9.3.1 - August 2022
  * Added model for "trck" types
  
#### 9.3.0 - May 2022
  * SWIFT Standard release update 2022 (live 21 November 2022)
  * Yearly revision of deprecation phase (see http://www.prowidesoftware.com/resources/deprecation-policy)
  * Updated gson dependency to 2.9.0
  * (GH-45) Fixed Json serialization in Java 17

#### 9.2.6 - March 2022
  * (GH-36) Added customizable datetime, date and time adapter in the MxWriteConfiguration, MxReadConfiguration
  * Changed the default date time serialization to local time with UTC offset format YYYY-MM-DDThh:mm:ss[.sss]+/-hh:mm
  * Changed the default time serialization to local time with UTC offset format hh:mm:ss[.sss]+/-hh:mm
  * Encapsulated the serialization options in a DTO, when calling xml or message methods in AbstractMX and AppHdr
  * Validate.notNull -> Objects.requireNonNull

#### 9.2.5 - January 2022
  * (GH-37) Updated dependency: gson:2.8.8 -> gson:2.8.9

#### 9.2.4 - December 2021
  * Added com.prowidesoftware.iso20022 as automatic module name in the MANIFEST for JPMS support

#### 9.2.3 - October 2021
  * Updated dependency: Apache Commons Lang 3.8.1 -> 3.12.0
  * Updated dependency: Apache Commons Text 1.6 -> 1.9
  * Updated dependency: Gson 2.8.2 -> 2.8.8

#### 9.2.2 - October 2021
  * (PW-584) Enhanced the XML serialization to use localized line separators

#### 9.2.1 - June 2021
  * NamespaceReader utility class made public with method to extract namespaces from XML, or to check if an element exists
  * NamespaceAndElementFilter made public, used by the parser, handy to implement a validator
  * (GH-26) Fixed AppHdr JSON conversion with explicit new namespace field as discriminator
  * (GH-24) Added a new MxWriteConfiguration and EscapeHandler API to tweak the serialization into XML

#### 9.2.0 - May 2021
  * SWIFT Standard release update 2021 (live 22 November 2021)
  * Yearly revision of deprecation phase (see http://www.prowidesoftware.com/resources/deprecation-policy)

#### 9.1.6 - April 2021
  * (GH-17|PW-506) Enhanced the XML format in the serializing, spaces and line breaks
  * (GH-18) Fixed NPE in json serialization/deserialization of XMLGregorianCalendar fractional second
  * Added customizable strategies to set the MxSwiftMessage metadata fields: reference, main amount, value date, etc...

#### 9.1.5 - December 2020
  * (GH-8) (JR-428) Fixed parser to skip unbounded content such as the @XmlAnyElement(lax = true) elements used in many schemas for supplementary data

#### 9.1.4 - November 2020
  * Fixed javadoc jar

#### 9.1.3 - October 2020
  * Fixed pom file

#### 9.1.2 - October 2020
  * Added AppHdrType enum and AppHdrFactory method to create headers with the enum as parameter
  * Added targetNamespace method to the AbstractMX
  * Internal SCM refactor for OS release
  * Revamped the parser implementation with SAX to avoid custom namespace preprocessing
  * Added AppHdrParser utility class
  * Removed the CopyableTo implementation from the generated model
  * Change the generic AbstractMX#parse to throw runtime exception when XML parameter is blank or null (same semantic as Mx classes parse method)

#### 9.1.1 - September 2021
  * Removed blank lines in MX writer (marshalling)
  * Fixed generic AbstractMX parse for system messages (xsys)

#### 9.1.0 - May 2020
  * SWIFT Standard release update 2020 (live 22 November 2020)
  * Yearly revision of deprecation phase (see http://www.prowidesoftware.com/resources/deprecation-policy)

#### 9.0.1 - May 2021
  * Added a new extensible interface based model for the application headers: AppHdr
  * Added support for the ISO Business Application Header version 2: head.001.001.02

#### 9.0.0 - May 2020
  * ISO 20022 module extracted from Prowide Integrator to its own library, with its own version from now on