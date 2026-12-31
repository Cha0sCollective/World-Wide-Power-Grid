"""Owner-approved graphical exception for one exact alpha; full headless remains mandatory."""
import hashlib
import json
import re
import xml.etree.ElementTree as ET

VERSION = '0.2.17-dev.cee120.4'
RUNTIME_SOURCE = '3eb5a341a260aa9a59d38eed50c9a20d89bf8c3b'
AUTHORIZATION = 'those notes look good, i approve the headless-only alpha exception for this exact build, go ahead and publish 0.2.17-dev.cee120.4'
ARTIFACTS = {
    "runtime": "e4bae55764a4292bee74df65fd6136e4b4bd48ff7bd64fbe93af77fe424577d9",
    "gametest": "49e0af11ace05d12e913dd306c63f4f742c013391feb49eba1a239e68bc49d43",
    "api": "a75b5fe80b58778b8fb871031fb60c829ff7f05d78880e1b8f5ae9eac5af8892",
    "cee_api": "d5792f888ddd4b72ef127d7dcfe8948ed2dcdcf9002f196ae974b8364dd3360a",
    "example": "17ef99aa7fb06acab09efb67badd3b27aff30250167049177d952ee86b46fcef",
    "upstream_example": "4a412dcc1bdc887b267588aa1f75b397403f9ce72aa1afa8076dec7b52aaa9b6",
    "maven_repository": "47a9cf302413b667447cca6ae1d350004261104fff0be8a1679f00d4769e8ac7",
    "api_sources": "1862a8763d1687e785b3928c92c64c4cb797d9183a853f9e0f45f25f4102f55b",
    "api_javadoc": "525da690e5494bb09f796ed52a481149b974372475eef10cd744b909a321a27e",
    "cee_api_sources": "00e2e53fa240830a8d2d7e9ecb35449651a88c0da88067003e69da41f13b9f34",
    "cee_api_javadoc": "bd81519d1ea2d1a157cea129c6360a37bf9c33014480c33d1000930df077818a",
    "example_sources": "2345cfb23c5204d815623fef1e68f90e29165a6ab253baa8ecfbd9f079ea9443",
    "upstream_example_sources": "5f094887f3b379149864e30e85502786717d0a67f69c472d45418c7e2367ac78"
}
WORLDS = {
    "stationary_yard": "c68d0f456f1a5fa6f541316a92c5a25444ec9757a21456c2c31aa01cd8ecf8ce",
    "base_workshop_world": "240c1bae35d633d5ad9042ec6734d838b52c8aaf91c2f534237a651f383d8884",
    "pinout_workshop_world": "152597982b2a5c938247fe56973fbca437a370c452987a40d1a7232f1f021db7"
}
CATALOG = '28c51c25097ff48e52dda1db4d7b6cb448c5b9f4ea47665da481d41e1a95f180'
HEADLESS_ARTIFACTS = {
    "runtime": "e4bae55764a4292bee74df65fd6136e4b4bd48ff7bd64fbe93af77fe424577d9",
    "api": "a75b5fe80b58778b8fb871031fb60c829ff7f05d78880e1b8f5ae9eac5af8892",
    "cee_api": "d5792f888ddd4b72ef127d7dcfe8948ed2dcdcf9002f196ae974b8364dd3360a",
    "example": "17ef99aa7fb06acab09efb67badd3b27aff30250167049177d952ee86b46fcef",
    "upstream_example": "4a412dcc1bdc887b267588aa1f75b397403f9ce72aa1afa8076dec7b52aaa9b6",
    "reference": "4b3aabc8fa87fc1261176918b3802d06b7ce1583e5fa87cceadee3a96b2fd6a6",
    "gametest": "49e0af11ace05d12e913dd306c63f4f742c013391feb49eba1a239e68bc49d43",
    "computercraft": "bf8dd119701560ea60085cf8c1076d32ffc99a1be5f8b99f6f3b174a88a208f8",
    "pinout": "d31c19c3c8aefb512922bf8086146127cad7ef9100d929a8fddcc2ab133fdd4a",
    "gauged": "070870134990b09388f99b65fbcd7f3eaa3793acc20c1acf962e9547ad78b6f9",
    "power_components": "73a130d1144f52fb94e6d7ed70c89692a2f7b7ad0476a4cfb81cde47a40261fd",
    "cee_runtime": "71916b60d3eb000b2b766b410e6dc5af58dbf3f1ff7da40080f3ee8d950393d7"
}
NOTES = '2292f97c51ad70e22d55de909171dd7d0e4ef15b0ca7178bdc6334eb30d2fec1'

COHORT_SHA = '2878ec353a01bbbed776cbc2bcf7d268ced523df5ca6eab2ec3b338d9fdd849f'
LOADED_RUNTIME = {
    "windows-latest": {
        "neoforge": {
            "version": "21.1.268",
            "sha256": "87410f8bab3e7381f2e4318bd5ee0f07ac91d5fcc86eb6521a31fc07352783e2"
        },
        "create": {
            "version": "6.0.10",
            "sha256": "ef87fe5709f1ba1f5b8bb20a2925b5afb4669e178fd6d8bf10c167759eefe37a"
        },
        "architectury": {
            "version": "13.0.12",
            "sha256": "aa558d884c9d35399bf5471e042d6be30c32e4a1cf0a5d06a4480ad49dba3ac0"
        }
    },
    "ubuntu-24.04": {
        "neoforge": {
            "version": "21.1.268",
            "sha256": "942ce53f94223902a8f91f438129518ed5645594f760e722b99909a6281230d7"
        },
        "create": {
            "version": "6.0.10",
            "sha256": "ef87fe5709f1ba1f5b8bb20a2925b5afb4669e178fd6d8bf10c167759eefe37a"
        },
        "architectury": {
            "version": "13.0.12",
            "sha256": "aa558d884c9d35399bf5471e042d6be30c32e4a1cf0a5d06a4480ad49dba3ac0"
        }
    }
}


HISTORY_SHA = '47102d6e8b6fb9e1c372a1e6a6bcec7e3680558caa0fbcdf0187311ade78f547'
TFMG_SHA = 'e62984a12a91e16012c64a9166ea28bab3d33d2ff87a816fdb2a2e4b079d295e'


def validate_continuation_reports(reports, api):
    retained = [r for r in reports if r.get('status') == 'reused']
    executed = [r for r in reports if r.get('status') == 'passed']
    api.require(len(reports) == 8 and len(retained) == 7 and len(executed) == 1,
                'Seven retained environments and one continuation are required')
    api.require(sum(len(r['jobs']) for r in retained) == 244
                and all(r.get('original_status') == 'passed' and r.get('execution_report') for r in retained),
                'Only 244 original passing jobs qualify')
    jobs = executed[0]['jobs']
    api.require(len(jobs) == 42 and 'reuse' not in executed[0]
                and all((j['platform'], j['backend'], j['profile']) == ('windows-latest', 'JAVA', 'ADDONS')
                        for j in jobs), 'All 42 Windows Java ADDONS jobs must come from the continuation')
    for group, run in ((retained, '53007405808'), (executed, '53013888166')):
        for report in group:
            ci = report.get('ci', {})
            api.require(report.get('source_sha') == report.get('launcher_source_sha') == ci.get('GITHUB_SHA') == RUNTIME_SOURCE
                        and ci.get('GITHUB_RUN_ID') == run and ci.get('GITHUB_RUN_ATTEMPT') == '1',
                        'Original and continuation execution identities must remain intact')


def validate_history(manifest, root, api):
    for key, digest in [('acceptance_history', HISTORY_SHA), ('tfmg_focused', TFMG_SHA)]:
        api.require(manifest.get(key, {}).get('sha256') == digest, 'Missing or changed alpha evidence: ' + key)
        api.locked_file(manifest[key], root)
    history = api.read(api.locked_file(manifest['acceptance_history'], root))
    for item in history['records'].values():
        api.locked_file(item, root)
    api.require(history['original_run'] == 53007405808 and history['original_conclusion'] == 'failure'
                and history['continuation_run'] == 53013888166 and history['continuation_conclusion'] == 'success'
                and history['retained'] == 244 and history['executed'] == 42,
                'Preserve the failed first run and exact frozen continuation')
    focused = api.read(api.locked_file(manifest['tfmg_focused'], root))
    for solver in ('NATIVE', 'JAVA'):
        result = focused[solver]
        api.require(result['tests_passed'] == 2 and result['mods']['wwpg']['sha256'] == ARTIFACTS['runtime']
                    and result['mods']['wwpg_tests']['sha256'] == ARTIFACTS['gametest'],
                    'Both optional TFMG checks must match the accepted artifacts')


def record(manifest, root, api):
    api.require(manifest.get('wwpg_version') == VERSION and manifest.get('api_version') == '1.0.0',
                'Headless alpha exception applies only to 0.2.17-dev.cee120.4')
    api.require(set(manifest.get('artifacts', {})) == set(ARTIFACTS) and
                all(manifest['artifacts'][role]['sha256'] == digest for role, digest in ARTIFACTS.items()),
                'Headless alpha requires the exact tested player, companion and SDK payloads')
    value = api.read(api.locked_file(manifest['alpha_release_exception'], root))
    api.require(value.get('schema') == 1 and value.get('scope') == 'cee120-0217-headless-alpha-4'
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
                'The exact owner-approved alpha notes must remain intact')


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
                and len(cohort.get('reports', [])) == 8, 'All eight combined headless reports are required')
    api.require(manifest['headless_acceptance']['sha256'] == COHORT_SHA,
                'The exact validated combined headless cohort is required')
    paths = [api.locked_file(item, root) for item in cohort['reports']]
    reports = [api.read(path) for path in paths]
    validate_history(manifest, root, api)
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
                api.require(job['platform'] not in units and count == 168, 'Each OS requires all 168 passing JVM tests')
                units[job['platform']] = count
            log = api.locked_file(job['log'], root).read_text(encoding='utf-8', errors='replace')
            for row in re.findall(r'WWPG_RUNTIME_INPUTS_VERIFIED: (\{[^\r\n]+\})', log):
                loaded = json.loads(row)
                if not {'wwpg', 'powergrid', 'electroenergetics'} <= loaded.keys(): continue
                expected = {'electroenergetics': ('1.21.1-1.2.0-132', '71916b60d3eb000b2b766b410e6dc5af58dbf3f1ff7da40080f3ee8d950393d7'),
                            'powergrid': ('0.6.2', 'e40d67a874431925d502af88e85064883c67936cfd689033d7df560cffcf19e7')}
                api.require(all(loaded[mod]['version'] == version and loaded[mod]['sha256'] == digest
                                for mod, (version, digest) in expected.items()), 'Actual loaded CEE/PG stack differs')
                api.require(all(loaded.get(mod, {}).get(key) == expected
                                for mod, descriptor in LOADED_RUNTIME[job['platform']].items()
                                for key, expected in descriptor.items()),
                            'Actual loaded NeoForge/Create/Architectury bytes differ')
                mode = 'reference' if job.get('reference') == 'upstream' else 'runtime'
                api.require(loaded['wwpg']['sha256'] == hashes[mode], 'Actual loaded player/reference differs')
                environments.add((job['platform'], job['backend'], job['profile']))
    api.require(units == {'windows-latest': 168, 'ubuntu-24.04': 168}, 'Both operating-system preparations are required')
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
