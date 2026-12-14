
# Changelog
All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](http://keepachangelog.com/en/1.0.0/)
and this project adheres to [Semantic Versioning](http://semver.org/spec/v2.0.0.html).

## [Unreleased]

- Keep documented first PrEP Screening outcomes across Facility sync for monthly MARP indicators 7 and 8 (UCSW-545, UCSW-546).

- Address Facility Codacy findings from PR #390 with behavior-preserving MARP and PrEP code, test, and report changes (UCSW-542).

- Show localized errors for future PrEP HIV-test and oral dispensing date attempts, and distinguish missing CTC IDs from malformed IDs in MARP HTS and PrEP Screening (Facility #363, #370 and #380, UCSW-539).

- Apply the approved prevention, PrEP dispensing and first HIV care confirmation counts to the MARPs monthly report (UCSW-540).

- Update the MARPs monthly report to the October indicator layout, with bilingual labels, separate population bands and explicit unavailable indicators (UCSW-540).

- Preserve entered PrEP blood pressure answers when the provider corrects a transient invalid glucose reading (Facility #389, UCSW-538).

- Keep a first Facility PrEP visit in draft until Screening has been saved (UCSW-539).

- Keep the PrEP Submit button functional when required HIV testing is declined and both refill cards are disabled (Facility #354, UCSW-539).

- Retain the selected Missed Appointments month and replace the rows on Refresh (Facility #359, UCSW-504 and UCSW-539).

- Record the HIV-positive closure on ordinary Submit for a Returning PrEP client with verified prior supply (Facility #355 and #365, UCSW-539).

- Apply the low-clearance PrEP Initiation restriction when a returned result belongs to an original pending specimen retained through a processed History amendment (Facility #352, UCSW-539).

- Process a PrEP History amendment with its original documented pending creatinine specimen and keep the original specimen and companion (Facility #342 and #389, UCSW-539).

- Carry a recorded Other Services None selection from completed same-day MARP into PrEP independently of referrals (Facility #361, UCSW-539).

- Open PrEP Visit History on Android with an ICU-compatible translation token delimiter (Facility #358, #372–374, #378 and #389, UCSW-539).

- Keep the live PrEP Screening notice consistent with the saved serum creatinine decision when a high glucose reading is present (Facility #349, #352 and #386, UCSW-539).

- Require a saved supply status before using a projection-only PrEP appointment for Due, Overdue and Missed Appointments (Facility #359, UCSW-539).

- Reopen saved diabetes and blood pressure answers in PrEP Screening Edit and display the recorded systolic and diastolic values in selected Visit History (Facility #389, UCSW-538).

- Validate systolic and diastolic readings in both PrEP Screening paths, with localized errors and the existing blood pressure warning thresholds (Facility #385, UCSW-533).

- Ask about pregnancy and breastfeeding once in PrEP Visit Type. Use the saved Visit Type answer in Initiation and retain older coded answers in History (Facility #368, UCSW-530).

- Carry a documented same-day MARP HIV test date into editable PrEP Screening, reject future dates, and ask about LEN availability while preserving stored stock-out codes (Facility #363, UCSW-528).

- Choose the oral PrEP next visit in Initiation using a localized four-day calendar and weekday display (Facility #371, UCSW-526).

- Carry confirmed pills left into the four-day oral PrEP appointment window and save the applicable fewer-pills reason (Facility #370, UCSW-525).

- Correct the PrEP profile back caption and use the same English breastfeeding wording in PrEP Registration and MARP (Facility #377, UCSW-520).

- Show bilingual waiting and missing collection date labels for pending PrEP hepatitis results while retaining the selected specimen and Record Results action (Facility #375, UCSW-521).

- Validate Oral TDF/FTC days and pills dispensed, including the weekend or public-holiday confirmation and editable one-pill-per-day default (Facility #369, UCSW-522).

- Save PrEP Not initiated directly from the reasons screen, show a localized error when no reason is selected, and allow visit Submit without Other Services for that decision (Facility #367, UCSW-519).

- Carry same-day MARP pregnancy and hepatitis answers into PrEP Visit Type and Screening. Refresh carried answers after a MARP correction while preserving provider changes and historical codes (Facility #361, UCSW-516).


- Carry referrals from the same completed MARP visit day into PrEP Other Services and filter current education and referral options before applying suggestions. Preserve provider choices and historical codes (Facility #360 and #362, UCSW-495 and UCSW-500).

- Use the agreed English and Kiswahili captions on the active PrEP HIV-positive closure action (Facility #355, UCSW-498).

- Keep PrEP clients due for required HIV testing without booking a refill. Read the confirmed HIV result when determining who can receive further PrEP services (Facility #354–355, UCSW-498).

- Use accepted PrEP visits for the Initiation status options, profile badge, register and monthly Missed Appointments Report. Stop follow-up after Discontinued and use the new appointment after Re-start (Facility #359, #364–366, UCSW-498).

- Update MARP register pagination after initial enrolment and when the list reaches a new page (Facility #384, UCSW-512).

- Treat 35 kg as meeting the PrEP Screening weight criterion and clarify the underweight message in English and Kiswahili (Facility #345–346, UCSW-513).

- Warn next to verified PrEP creatinine clearance below 60 mL/min and require a new injectable route choice when a saved Oral selection becomes ineligible (Facility #352, UCSW-511).

- Show the selected PrEP creatinine specimen’s original serum units, clearance, status and verified dates in localized Test Results cards (Facility #350, UCSW-502).

- Reuse dated, verified serum creatinine results in later PrEP Screening and show localized diabetes reminders for overdue results (Facility #349, UCSW-508).

- Keep PrEP kidney screening available for clients taking medicines that affect the kidneys. Use localized reminders in Screening and Oral Initiation while retaining verified low-clearance restrictions (Facility #348, UCSW-503).

- Validate PrEP Screening serum creatinine against the selected unit, recheck the reading after a unit change, and show localized errors (Facility #347, UCSW-501).

- Capture known kidney disease and serum creatinine in PrEP Screening, calculate read-only clearance, and show the applicable Oral reminder and recorded laboratory units (Facility #346, UCSW-499).

- Ask for the client's weight before the kidney questions in PrEP Screening and accept 10–300 kg with localized validation (Facility #345, UCSW-496).

- Enforce one pending PrEP creatinine specimen across visits and sync replay. Keep exact Test Results reconciliation for historical duplicates and commit loss and replacement together (Facility #342, UCSW-490).

- Require an explicit disposition for a pending creatinine specimen in PrEP Screening. Record the returned result and its date, keep waiting specimens open, or close a lost specimen with an optional replacement (UCSW-490, Facility #342).

- Isolate Kituoni MARP PEP test fixtures and verify exact local processing and retry with complete Biomedical answers (UCSW-471).

- Hide unverified collection-date lines on pending and resulted HBV and HCV rows in MARP Test Results (UCSW-488).

- Localize PrEP captions and validation, both condom quantities, oral dispensing limits, shared MARP and PrEP hepatitis results, All Clients, downstream Jipime enrollment and kit issuance, and recorded MARP visit types in History (UCSW-485).

- Hide unselected maternal choices for male and unknown-sex clients when opening PrEP Other Services. Preserve the maternal choices recorded on the selected visit (UCSW-478, UCSW-462, #286).

- Validate reopened PrEP draft ancestry before reading its retired submissions (UCSW-461).

- Reopen exact saved high glucose when the original Screening treatment hold can be verified (UCSW-458).
- Allow a verified PrEP History replacement returned to draft by the earlier creatinine refusal to submit again (UCSW-461, #332).

- Refresh PrEP History after an edit and process revised Not Initiated reasons while retaining the verified original creatinine specimen and source events (#332, UCSW-461).

- Preserve exact saved PrEP Screening glucose readings and their clinical interpretation when reopening visits, while enforcing the five-character limit on new readings (UCSW-458).

- Package Kituoni tester `1.5.0-Beta8` (versionCode 67) with normal spacing between Dizziness and Other when LEN injection-site effects are hidden in PrEP Initiation (UCSW-457).

- Package Kituoni tester `1.5.0-Beta7` (versionCode 67) with PrEP restrictions based on the current hypertension treatment branch and the saved Screening decision (UCSW-451).

- Package Kituoni tester `1.5.0-Beta6` (versionCode 67) with direct lab-reported creatinine clearance for new PrEP results, preserved legacy serum measurements, and independently due HBV and HCV Screening questions (UCSW-451).

- Package Kituoni tester `1.5.0-Beta5` (versionCode 67) with MARP and PrEP notice severity calibrated to the provider action. Recalculate the Screening injectable-only guidance from current and verified historical renal evidence (UCSW-451).

- Package the December Kituoni tester as `1.5.0-Beta4` (versionCode 67) with measured-weight eligibility and Screening reading length validation (UCSW-455).

- Validate the entry length for PrEP Screening blood pressure and glucose readings (UCSW-455).

- Derive PrEP Screening eligibility from the measured weight in English and Kiswahili, and retain historical weight answers (UCSW-455).

- Package Kituoni tester `1.5.0-Beta3` (versionCode 67) with eligibility-gated injectable-only Screening guidance and localized Initiation wizard titles (UCSW-451, UCSW-446).

- Package the December Kituoni tester build as `1.5.0-Beta2` (versionCode 67), including the PrEP Screening notices and localization, the successful-save dialog correction, and selected MARP Visit History (UCSW-451, UCSW-446, UCSW-452, UCSW-454).

- Allow PrEP visit submission after Screening intentionally hides the diabetes treatment question. Use Core `2.2.8-KITUONI-UCSW-452-SNAPSHOT` (UCSW-452, #338).

- Show the latest PrEP visit first in History across long gaps so its Edit action stays on the correct visit (UCSW-343).

- Show the MARP monthly report title and Reports icon accessibility label in the selected app language (UCSW-24, #222).

- Refresh MARP Monthly Question 1 from committed enrollment data when an older tally is stale (UCSW-44).

- Show the localized elevated blood pressure referral prompt in PrEP Screening (#337).

- Show the localized PrEP Screening hyperglycemia referral prompt for readings above 11.0 mmol/L (#338).

- Use the standard Native Form mask to format and validate the 14-digit CTC ID in PrEP Screening and MARP HTS (#331, UCSW-450).

- Open the enrolled client’s PrEP profile after a successful save and retain the form if saving fails (#330).

- Record one or more reasons when PrEP is not initiated and show them in the selected visit’s History (#332).

- Update the PrEP Initiation preference question in English and Kiswahili (#333).

- Label the duration as days of PrEP dispensed in Initiation and visit History (#334, #339).

- Accept ten-digit phone numbers starting with zero in All Clients and All Families registration (#327).

- Show each recorded health education topic and delivery mode in the selected MARP visit History (#328).

- Use the localized Hepatitis heading in MARP Test Results (#329).

- Use the localized MARP Reports title in the Facility report viewer (#335).

- Preserve the verified ineligible PrEP Screening outcome when a dated History correction still meets an independent ineligibility criterion, so the corrected visit can be processed (UCSW-327).

- Refresh Facility monthly PrEP follow-up counts from committed visits, including late projections for earlier months (UCSW-80).

- Keep the recorded acute HIV symptom answer editable in dated corrections to a verified ineligible first PrEP Screening, so History Save preserves the provider's answer (UCSW-327).

- Keep the saved acute HIV symptom answer visible and editable in same-day History for the exact completed first PrEP Screening (UCSW-262).

- Reopen the same PrEP visit for Initiation when a verified correction changes completed first Screening from ineligible to eligible. Preserve the service date and revision history (UCSW-262).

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

### Earlier MARP feature branch changes

- Record the mode of delivery for each Kituoni MARP Health Education topic in English and Kiswahili, including topic-specific Other channels, and restore the answers in Visit History ([#253](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/253), UCSW-54). No version or dependency changes.
- Suggest an editable Negative HIV result for the eligible first Kituoni MARP visit and require provider verification before recording it ([#244](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/244)). No version or dependency changes.
- Record pregnancy or breastfeeding status in Kituoni MARP Client Status for women in the maternal high-risk group. Prefill the first visit from screening and make the saved current or latest status available to other visit forms ([#239](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/239)).
- Start Kituoni MARP screening for female clients with required pregnancy and breastfeeding questions in English and Kiswahili. Route applicable Yes answers to the dedicated High Risk branch ([#225](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/225)).
- Add the bilingual pregnancy and breastfeeding High Risk checklist and its sole dominant MARP group. Save the applicable intake answers with enrollment and show the existing no-group outcome when None is selected ([#226](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/226)).
- Use the register wording and recorded sex for Kituoni MARP Other Services and Referrals. Retain historical detail until the provider replaces the corresponding choice ([#258](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/258)).
- Use the bilingual TB Screening and STI Screening titles in the Kituoni MARP forms ([#257](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/257)).
- Use Core `2.2.2-KITUONI-UCSW-186-VISIT-14-SNAPSHOT` to complete and queue Kituoni MARP Behavioral visits with valid saved Health Education, including None. The app version stays at 1.4.0 (67) ([#251](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/251), UCSW-186).
- Use the bilingual register wording for Kituoni MARP Health Education. Record PrEP and PEP as separate topics or select None when no education was given ([#252](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/252), UCSW-51). No version or dependency changes.
- Show the shared Kituoni MARP PEP Assessment in Structural Services after GBV Screening records Sexual violence. Flag an earlier No PEP needed answer for provider review in both cards ([#250](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/250), UCSW-50). No version or dependency changes.
- Use the bilingual register wording and checklist for Kituoni MARP GBV Screening. Record None and Not assessed distinctly, allow multiple types of violence, and restore saved answers in Visit History ([#255](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/255), UCSW-55). No version or dependency changes.
- Ask whether the client requires PEP before recording a PEP service in Kituoni MARP Biomedical Services. Display historical answers in Visit History and preserve their original observations on resave ([#249](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/249), UCSW-53). No version or dependency changes.
- Rename the Kituoni MARP Structural Services checklist item and form title to GBV Screening in English and Uchunguzi wa Ukatili wa kijinsia in Kiswahili ([#254](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/254), UCSW-57). No version or dependency changes.
- Show Kituoni MARP Cervical Cancer Screening in Biomedical Services for nonpregnant female clients, including breastfeeding clients. Refresh the checklist after Client Status saves and preserve previously recorded screening answers ([#247](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/247), UCSW-47).
- Resolve the existing OpenSRP Plan Evaluator `0.0.19-SNAPSHOT` from a repository restricted to that exact coordinate, with the upstream Apache-2.0 attribution and license (UCSW-48).
- Hide Family Planning in Kituoni MARP Biomedical Services while the client is pregnant, allow submission without it, and restore it in the same visit after saving a breastfeeding or non-pregnant status ([#246](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/246), UCSW-48).
- Classify and process otherwise complete pregnant Biomedical visits without a Family Planning answer. Use Core `2.2.0-KITUONI-UCSW-48-VISIT-9-SNAPSHOT`, which exports the KVP completion repair. The facility app version remains 1.4.0 (67) (UCSW-48).
- Apply English and Kiswahili register wording to Kituoni MARP Biomedical visit forms and list Negative before Positive for HBV and HCV ([#245](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/245), UCSW-49). No version or dependency changes.
- Use the bilingual register wording and result order for Kituoni MARP HTS. Record refusal to receive results as a distinct outcome without requiring CTC data ([#242](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/242)). No version or dependency changes.
- Simplify Kituoni MARP HTS by removing Client Type and the post-test counselling question. Require a bilingual CTC ID for either CTC enrolment option on Positive and Known positive results, and format pasted 14-digit IDs with leading zeros preserved ([#241](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/241)). No version or dependency changes.
- Use the bilingual Other MARP categories checklist in Kituoni Client Status. Filter register groups by dominant group, sex and age, preserve eligible screening defaults and require an exclusive None or at least one group ([#240](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/240)). No version or dependency changes.
- Use the bilingual Visit Type labels in Kituoni MARP Client Status. Save a first Transfer in or Return programme date as the MARP enrolment date, show it on the profile and retain it when re-saving the same visit type through Visit History. Use the register date for monthly enrolment reporting and backfill missing system dates from registration events in database version 32 ([#238](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/238)).
- Keep partial Kituoni MARP visits available from the profile. Return to the profile and hide the visit actions after all four service cards are submitted, then restore the follow-up action on the next device calendar day ([#237](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/237)).
- Use the bilingual MARPS register group names and eligibility rules for the dominant group at Kituoni enrollment. Save the selected group and the remaining eligible groups under their existing codes ([#235](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/235)).
- Update the Kituoni vAGYW checklist and make it required when shown. Offer the localized enrollment option for qualifying answers and clear stale criteria after backtracking ([#232](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/232)).
- Ask a single bilingual sexual intercourse question in Kituoni MARP screening. Route No directly to Other Groups and Yes to Discordant Couple ([#231](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/231)).
- Show None in English and Hakuna in Kiswahili for the exclusive, non-qualifying vAGYW screening answer in Kituoni ([#230](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/230)).
- Replace Kituoni MARP Other Groups with a bilingual checklist and add enrollment groups for long-distance truck drivers, fisherfolk, miners, and other key and vulnerable populations. Keep legacy enrollment codes and labels available ([#233](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/233)).
- Move bilingual Discordant Couple screening after Sexual Behaviour in Kituoni and offer the Discordant partner group when a qualifying partner parameter is selected ([#228](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/228)).
- Use bilingual Drug Use screening wording and show the matching dominant enrollment option for injecting or non-injecting drug use in Kituoni ([#227](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/227)).
- Hide MARP/PrEP Enrollment before age 15. From All Clients, open the client profile for MARP clients so eligible clients can use the overflow action to reopen their saved MARP profile with a localized enrollment message ([#224](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/224)).
- Use MARP wording in English and Kiswahili across Kituoni enrollment, client navigation, services, and related forms ([#222](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/222)).
- Use MHR and WHR in Kituoni screening, enrollment, Client Status, and MARP profiles, with bilingual enrollment and Client Status options and the existing group codes ([#223](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/223)).
- Offer same-day Process Visit after all four MARP cards are submitted. Read the exact successful local projections before showing PrEP Registration Pending or Register, and preserve the same-day lock, next-day route, existing PrEP registration status and eligibility exclusions. Consume Core `2.2.4-KITUONI-UCSW-200-VISIT-23-SNAPSHOT`. The app version stays at 1.4.0 (67) ([#260](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/260), UCSW-200).
- Classify and process otherwise complete pregnant Biomedical visits with Cervical Cancer Screening hidden. Use Core `2.2.1-KITUONI-UCSW-47-VISIT-10-SNAPSHOT`, which exports the KVP completion change. The facility app stays at 1.4.0 (67) ([#247](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/247), UCSW-47).
- Preserve a first Kituoni MARP visit’s New type across repeated Biomedical Visit History edits ([#242](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/242), UCSW-41). No version or dependency changes.
- Show the localized Discordant Couple checklist error when either Next control is tapped and allow the user to continue after selecting parameters ([#228](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/228)).
- Clear a skipped injecting answer and keep the reselected dominant MARP group when saving after Drug Use backtracking ([#227](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/227)).
- Show the localized required-field prompt when Next is tapped with an empty pregnancy and breastfeeding High Risk checklist, and clear the prompt after a selection ([#226](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/226)).
- Preselect and validate sole MHR and WHR enrollment choices, and restore and display saved secondary groups in Client Status, visit history and the MARP profile ([#223](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/223)).
- Filter eligible MARP enrollment groups in both languages using the screening form field ([#222](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/222)).
- Integrate Kituoni startup and post-login fixes with Rhino pinned to 1.7.13, CHW Core 2.2.0-MOTHER-MENTOR-ALPHA-53-UCSW-92-ENTRY-INTEGRATION-MOH-SNAPSHOT, and Android NDK 28.0.12433566 ([#222](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/222)).
- Remove the IEC/SBCC count form from Kituoni MARP Behavioral Services and hide it in Visit History. Complete the card with Health Education and retain historical count observations on edit ([#251](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/251), UCSW-52). No version or dependency changes in the facility checkpoint.
- Remove the MAT form from Kituoni MARP Biomedical Services and Visit History display while keeping MAT referrals and preserving historical MAT observations on resave ([#248](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/248), UCSW-46). No version or dependency changes.
- Remove the PrEP Assessment page and its two questions from male and female Kituoni MARP screening. Continue directly from Other Groups to MARP Enrollment ([#234](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/234)).
- Remove the separate Mobile Population question and retire its group for new Kituoni MARP screening and enrollment while preserving existing enrollments ([#230](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/230)).
- Remove the prisoner/inmate question and retire Prisoners and Rumandee as choices for new Kituoni MARP screening and enrollment while preserving existing enrollments ([#229](https://github.com/Digital-Square-Tanzania/opensrp-client-chw-hf/issues/229)).
