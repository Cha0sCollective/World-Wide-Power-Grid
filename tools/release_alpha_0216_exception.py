"""Owner-approved graphical exception for one exact alpha; full headless remains mandatory."""
import hashlib
import json
import re
import xml.etree.ElementTree as ET

VERSION = '0.2.16-dev.cee120.1'
RUNTIME_SOURCE = '8386bb4aafdbbe689dded329a2b3920b6618051a'
AUTHORIZATION = 'those notes look good, i approve the headless-only alpha exception for this exact build, go ahead and publish 0.2.16-dev.cee120.1'
ARTIFACTS = {
    "runtime": "d77256ce2036ea37c91d91349cc4f859d68a6e0b5b928415872e5f6280f9793c",
    "gametest": "1206767798bcdaf19206e8ec35e5a3b6f8cb2fc3de45360001030ead993973ab",
    "api": "a75b5fe80b58778b8fb871031fb60c829ff7f05d78880e1b8f5ae9eac5af8892",
    "cee_api": "d5792f888ddd4b72ef127d7dcfe8948ed2dcdcf9002f196ae974b8364dd3360a",
    "example": "17ef99aa7fb06acab09efb67badd3b27aff30250167049177d952ee86b46fcef",
    "upstream_example": "4a412dcc1bdc887b267588aa1f75b397403f9ce72aa1afa8076dec7b52aaa9b6",
    "maven_repository": "8657570cd79e2389a6ce4d3b5ef6cce6c6846ae6488e4bafde55666cdd5f92f4",
    "api_sources": "1862a8763d1687e785b3928c92c64c4cb797d9183a853f9e0f45f25f4102f55b",
    "api_javadoc": "7fd9bb08b4a258889dfabed06b4696cebe7c5189a3136f74aaa5ebb4d03ed533",
    "cee_api_sources": "00e2e53fa240830a8d2d7e9ecb35449651a88c0da88067003e69da41f13b9f34",
    "cee_api_javadoc": "c2d2473046866a166b9c7964ae65bd5e7a3f575eb0e7bf84a4bad0c165f77330",
    "example_sources": "c35f6c2486dab046aa03dd8ec79fd6ad97cc23de8d4c52b50276cecc15d2123b",
    "upstream_example_sources": "2091b3134e97492699ec6d9d3d3eb50d0dd816b56c10916fe843c20323a59dfa"
}
WORLDS = {
    "stationary_yard": "f458c39401f20823abef67a3a4fd71575e9eee7532d669a795e0429dbfcd3bad",
    "base_workshop_world": "437fdf9624051b0acba8933c2126a659fbd46db8fdc9222356d8710b045a9f9d",
    "pinout_workshop_world": "a8ea3d0d83db3d66d6573a91a9293ebae4d5e8c6717ddf802914124ba046d325"
}
CATALOG = '2c6168d8c6f1a101502867e35a7d046355b31ee62e15666305f706406246c330'
HEADLESS_ARTIFACTS = {
    "runtime": "d77256ce2036ea37c91d91349cc4f859d68a6e0b5b928415872e5f6280f9793c",
    "api": "a75b5fe80b58778b8fb871031fb60c829ff7f05d78880e1b8f5ae9eac5af8892",
    "cee_api": "d5792f888ddd4b72ef127d7dcfe8948ed2dcdcf9002f196ae974b8364dd3360a",
    "example": "17ef99aa7fb06acab09efb67badd3b27aff30250167049177d952ee86b46fcef",
    "upstream_example": "4a412dcc1bdc887b267588aa1f75b397403f9ce72aa1afa8076dec7b52aaa9b6",
    "reference": "1bdb97fb83acf2949680877307caf87c9702ace9d1399e3f43dfb0dd7854d1c9",
    "gametest": "1206767798bcdaf19206e8ec35e5a3b6f8cb2fc3de45360001030ead993973ab",
    "computercraft": "bf8dd119701560ea60085cf8c1076d32ffc99a1be5f8b99f6f3b174a88a208f8",
    "pinout": "d31c19c3c8aefb512922bf8086146127cad7ef9100d929a8fddcc2ab133fdd4a",
    "gauged": "070870134990b09388f99b65fbcd7f3eaa3793acc20c1acf962e9547ad78b6f9",
    "power_components": "73a130d1144f52fb94e6d7ed70c89692a2f7b7ad0476a4cfb81cde47a40261fd",
    "cee_runtime": "71916b60d3eb000b2b766b410e6dc5af58dbf3f1ff7da40080f3ee8d950393d7"
}
NOTES = '9a9f7b1159690a436847f9b1a213eb916fdf513737772b65106e2a918a7fabdb'


COHORT_SHA = '1d59fdf26428412be9747cbad5dbd3cc97a98c290f2ec2d7261fde0c5ea104b5'
HISTORY_SHA = 'e40b4774296c3a5b92b3bb9718fe37dc727636a39b954d0b077d81cc6b11bdf0'
FIXTURE_SOURCE = 'c11d7077017d52dbe6dce674898bf945f2078391'


def validate_continuation_reports(reports, api):
    retained = [report for report in reports if report.get('status') == 'reused']
    executed = [report for report in reports if report.get('status') == 'passed']
    api.require(len(reports) == 9 and len(retained) == 8 and len(executed) == 1,
                'Exact eight retained environment views and one starter continuation are required')
    api.require(sum(len(report['jobs']) for report in retained) == 285
                and [job['id'] for report in executed for job in report['jobs']] == ['windows-latest/JAVA/starter'],
                'Only the original 285 passing entries and one starter lifecycle qualify')
    api.require(sum(report.get('original_status') == 'failed' for report in retained) == 1,
                'The original failed environment must remain identified as failed')
    api.require(all(report.get('ci', {}).get('GITHUB_RUN_ID') == '51986326479'
                    and report.get('launcher_source_sha') == RUNTIME_SOURCE for report in retained)
                and all(report.get('ci', {}).get('GITHUB_RUN_ID') == '51990657269'
                    and report.get('launcher_source_sha') == FIXTURE_SOURCE for report in executed),
                'Original and continuation execution identities must remain intact')


def record(manifest, root, api):
    api.require(manifest.get('wwpg_version') == VERSION and manifest.get('api_version') == '1.0.0',
                'Headless alpha exception applies only to 0.2.16-dev.cee120.1')
    api.require(set(manifest.get('artifacts', {})) == set(ARTIFACTS) and
                all(manifest['artifacts'][role]['sha256'] == digest for role, digest in ARTIFACTS.items()),
                'Headless alpha requires the exact tested player, companion and SDK payloads')
    value = api.read(api.locked_file(manifest['alpha_release_exception'], root))
    api.require(value.get('schema') == 1 and value.get('scope') == 'cee120-0216-headless-alpha-1'
                and value.get('wwpg_version') == VERSION and value.get('runtime_source_sha') == RUNTIME_SOURCE
                and value.get('source_sha') == manifest.get('source_sha')
                and re.fullmatch('[0-9a-f]{40}', manifest.get('source_sha', ''))
                and manifest['source_sha'] != '0' * 40
                and value.get('runtime_sha256') == ARTIFACTS['runtime']
                and value.get('gametest_sha256') == ARTIFACTS['gametest'], 'Headless alpha source/artifact identity differs')
    api.require(value.get('owner_authorization') == AUTHORIZATION, 'Exact headless-only alpha authorization is required')
    api.require(value.get('full_headless_acceptance') is True and value.get('full_graphical_acceptance') is False
                and value.get('new_graphical_client_run') is False,
                'Only graphical acceptance is excepted; passing full headless evidence remains required')
    scope = api.read(api.locked_file(value['source_scope'], root))
    api.require(scope.get('tested_source_sha') == RUNTIME_SOURCE and scope.get('publication_source_sha') == manifest['source_sha']
                and scope.get('protected_runtime_diff') == [] and scope.get('runtime_payload_identical') is True,
                'Publication source must retain the tested runtime')
    return value


def validate_presentation(manifest, root, config, api):
    value = record(manifest, root, api)
    expected = api.read(api.locked_file(value['presentation'], root))
    from release_downloads import notes
    api.require(config == expected and hashlib.sha256(notes(VERSION, config).encode('utf-8')).hexdigest() == NOTES,
                'The exact owner-edited alpha notes must remain intact')


def validate(manifest, root, api):
    value = record(manifest, root, api)
    api.require(manifest.get('acceptance_policy') == 'separated-v2' and manifest.get('unresolved_failures') == []
                and manifest.get('stationary_yard_policy') == 'combined-pinout-v1', 'Unexpected alpha acceptance policy/failures')
    spec_path = api.locked_file(value['catalog'], root)
    api.require(api.sha(spec_path) == CATALOG, 'The exact accepted 286-job CEE catalog is required')
    spec = api.read(spec_path)
    cohort = api.read(api.locked_file(manifest['headless_acceptance'], root))
    api.require(cohort.get('schema') == 2 and cohort.get('policy') == 'separated-v2' and
                cohort.get('suite') == 'full-headless' and cohort.get('status') == 'passed'
                and not cohort.get('historical_review_only') and 'reuse' not in cohort
                and len(cohort.get('reports', [])) == 9, 'Exact combined headless reports are required')
    api.require(manifest['headless_acceptance']['sha256'] == COHORT_SHA,
                'The exact validated combined cohort is required')
    api.require(manifest.get('acceptance_history', {}).get('sha256') == HISTORY_SHA,
                'Original failure and continuation history must be retained')
    history = api.read(api.locked_file(manifest['acceptance_history'], root))
    api.require(history.get('original_run') == 51986326479 and history.get('original_conclusion') == 'failure'
                and history.get('continuation_run') == 51990657269 and history.get('continuation_conclusion') == 'success'
                and history.get('retained_passing_entries') == 285 and history.get('rerun_entries') == 1
                and history.get('runtime_source_sha') == RUNTIME_SOURCE and history.get('fixture_source_sha') == FIXTURE_SOURCE,
                'Continuation must not relabel the original failed run')
    paths = [api.locked_file(item, root) for item in cohort['reports']]
    reports = [api.read(path) for path in paths]
    validate_continuation_reports(reports, api)
    hashes = reports[0]['artifact_hashes']
    api.require(all(report.get('artifact_hashes') == HEADLESS_ARTIFACTS for report in reports),
                'Headless reference, CEE and optional dependency inputs must retain their exact tested hashes')
    api.require(all(hashes.get(role) == ARTIFACTS[role] for role in
                    ('runtime', 'gametest', 'api', 'cee_api', 'example', 'upstream_example')),
                'Headless tests used different frozen artifacts')
    import suite_evidence
    previous_root = suite_evidence.ROOT
    # Portable captures keep producer-relative paths. Only their filesystem
    # anchor changes; every original descriptor, byte count and hash stays locked.
    suite_evidence.ROOT = root
    try:
        seen = suite_evidence.validate_reports(paths, 'full-headless', RUNTIME_SOURCE, hashes, catalog_contract=spec)
    finally:
        suite_evidence.ROOT = previous_root
    api.require(len(seen) == 286, 'The complete 286-job headless acceptance is required')
    exports = set()
    environments = set()
    units = {}
    for report in reports:
        for job in report['jobs']:
            if job.get('operation') == 'export': exports.add(job['archive']['sha256'])
            if job.get('operation') == 'prepare':
                prepared = api.read(api.locked_file(job['proof'], root))
                count, names = 0, set()
                for item in prepared['junit']:
                    suite = ET.parse(api.locked_file(item, root)).getroot()
                    name = suite.attrib.get('name')
                    api.require(name not in names and all(int(suite.get(k, '-1')) == 0
                                for k in ('failures', 'errors', 'skipped')), 'Unit evidence is duplicated or failing')
                    names.add(name); count += int(suite.get('tests', '0'))
                api.require(job['platform'] not in units and count == 164, 'Each OS requires all 164 passing JVM tests')
                units[job['platform']] = count
            log = api.locked_file(job['log'], root).read_text(encoding='utf-8', errors='replace')
            for row in re.findall(r'WWPG_RUNTIME_INPUTS_VERIFIED: (\{[^\r\n]+\})', log):
                loaded = json.loads(row)
                if not {'wwpg', 'powergrid', 'electroenergetics'} <= loaded.keys(): continue
                expected = {'electroenergetics': ('1.21.1-1.2.0-132', '71916b60d3eb000b2b766b410e6dc5af58dbf3f1ff7da40080f3ee8d950393d7'),
                            'powergrid': ('0.6.2', 'e40d67a874431925d502af88e85064883c67936cfd689033d7df560cffcf19e7')}
                api.require(all(loaded[mod]['version'] == version and loaded[mod]['sha256'] == digest
                                for mod, (version, digest) in expected.items()), 'Actual loaded CEE/PG stack differs')
                api.require(all(loaded[mod]['version'] == version for mod, version in
                                {'neoforge': '21.1.268', 'create': '6.0.10', 'architectury': '13.0.12'}.items()),
                            'Actual loaded runtime dependency version differs')
                mode = 'reference' if job.get('reference') == 'upstream' else 'runtime'
                api.require(loaded['wwpg']['sha256'] == hashes[mode], 'Actual loaded player/reference differs')
                environments.add((job['platform'], job['backend'], job['profile']))
    api.require(units == {'windows-latest': 164, 'ubuntu-24.04': 164}, 'Both operating-system preparations are required')
    api.require(environments == {(p, b, i) for p in ('windows-latest', 'ubuntu-24.04')
                                for b in ('NATIVE', 'JAVA') for i in ('BASE', 'ADDONS')}, 'All eight actual loaded environments are required')
    for role, digest in WORLDS.items():
        api.require(manifest[role]['sha256'] == digest and digest in exports, 'Alpha world is not the exact tested/reopened export')
        with api.checked_zip(api.locked_file(manifest[role], root)) as archive:
            headers = [n for n in archive.namelist() if n.endswith('/WWPG_MANIFEST.json')]
            api.require(len(headers) == 1, 'World inventory is ambiguous')
            header = json.loads(archive.read(headers[0]))
            api.require(header.get('target') == VERSION and header.get('jar', {}).get('sha256') == ARTIFACTS['runtime'],
                        'World version or runtime differs')
    validate_presentation(manifest, root, api.read(api.locked_file(value['presentation'], root)), api)
