
# Changelog
All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](http://keepachangelog.com/en/1.0.0/)
and this project adheres to [Semantic Versioning](http://semver.org/spec/v2.0.0.html).

## [Unreleased]

- Show the latest PrEP visit first in History across long gaps so its Edit action stays on the correct visit (UCSW-343).

- Show the MARP monthly report title and Reports icon accessibility label in the selected app language (UCSW-24, #222).

- Refresh MARP Monthly Question 1 from committed enrollment data when an older tally is stale (UCSW-44).

- Preserve the verified ineligible PrEP Screening outcome when a dated History correction still meets an independent ineligibility criterion, so the corrected visit can be processed (UCSW-327).

- Refresh Facility monthly PrEP follow-up counts from committed visits, including late projections for earlier months (UCSW-80).

- Keep the recorded acute HIV symptom answer editable in dated corrections to a verified ineligible first PrEP Screening, so History Save preserves the provider's answer (UCSW-327).

- Guard ordinary PrEP Screening against distinct creatinine collections on an already documented clinic day and replacement dates before the original specimen (UCSW-77).

- Let providers record a sole HIV-positive PrEP stop from a Returning visit after verified Positive Screening, with closure through Process (UCSW-80).

- Localize the no-specimen-action choice in both PrEP Screening creatinine selectors (UCSW-77).

- Label unverified HBV and HCV collection dates in the Kituoni PrEP and MARP Test Results lists (UCSW-79).

- Persist the actual Tanzania clinic day for new ordinary Kituoni MARP enrollments (UCSW-44).

- Show the corroborated collection day for processed HBV and HCV specimens in Kituoni PrEP and MARP Profiles (UCSW-79).

- Match Mama Kinara typography and spacing in Kituoni MARP Clients rows, with a slim chevron and a regular-weight blue dominant category (UCSW-411).

- Set the NACP build label to `1.5.0-Beta1` (versionCode 67). Compile host JVM tests with Java 11 and run them with Robolectric 4.13 (UCSW-366).

- Process valid submitted MARP Biomedical cards when optional services were left untouched. Use Core `2.2.8-KITUONI-UCSW-407-BIOMEDICAL-SNAPSHOT` (UCSW-407).

- Keep eligible Screening and Initiation available when an ordinary PrEP draft retains Visit Type from an earlier clinic day. Keep the original visit date and evaluate current renal restrictions on the live clinic day (UCSW-401).

- Resume the exact shared PEP draft from the ordinary MARP Biomedical service card and keep submitted History edits on their selected submission (UCSW-181, UCSW-50, UCSW-53).

- Restore the shared PEP answers in ordinary MARP Biomedical Services and submit the same draft at its original service instant (UCSW-181, UCSW-50, UCSW-53).

- Leave the selected MARP Other Services History record unchanged when Save and Submit return the same answers (UCSW-397).

- Select Core `2.2.7-KITUONI-UCSW-401-DIABETES-TIMESTAMPS-SNAPSHOT` to restore Submit for verified carried PrEP drafts with earlier lock timestamps (UCSW-401).

- Preserve documented MARP HIV test dates in PrEP Screening. Require the actual test date for an undated MARP suggestion on both same-day and carried drafts, and keep the explicit choice for a new test performed today (UCSW-401).

- Use the original PrEP visit day for unanswered MARP-prefillable fields on an exact carried draft and retain saved clear values (UCSW-401).

- Preserve the exact PrEP medicine decision from explicit Submit for processing and retries, including Continuing LEN stock-out across clinic-day rollover (UCSW-401).

- Keep the PrEP Screening card completed and Initiation available when the exact accepted Transfer-in or Returning draft is reopened after clinic-day rollover (UCSW-401).

- Preserve the exact accepted Screening restriction when reopening a PrEP draft after clinic-day rollover, with renal cadence evaluated on the current clinic day (UCSW-401).

- Use one exact PrEP profile state for Provide, Continue and Process, including earlier unfinished visits and the same-day processing receipt (UCSW-401). Select Core `2.2.7-KITUONI-UCSW-401-PROFILE-SNAPSHOT`.

- Keep one current MARP Biomedical visit and reporting row after a processed History edit or replay, including visits stored with a local-time wire timestamp (UCSW-390).

- Route typed PrEP creatinine mutations through a versioned event and recover retained operations without replacing legacy projections (UCSW-366).

- Use MARP Enrollment in English and Usajili wa MARP in Kiswahili for both Kituoni profile menu captions (UCSW-405).

- Integrate the Kituoni MARP/PrEP changes, exact renal specimen and appointment processing, and reviewed Biomedical wording (UCSW-366). Select Core `2.2.7-KITUONI-UCSW-366-COMBINED-SNAPSHOT`.
