"""Owner-approved graphical exception for one exact alpha; full headless remains mandatory."""
import hashlib
import json
import re
import xml.etree.ElementTree as ET

VERSION = '0.2.17-dev.cee120.1'
RUNTIME_SOURCE = '6fbd6b1a97ff1f0e31c5e3d1b18d18c685c2a690'
AUTHORIZATION = 'those notes look good, i approve the headless-only alpha exception for this exact build, go ahead and publish 0.2.17-dev.cee120.1'
ARTIFACTS = {
    "runtime": "961224d1523eb6baac4e4fbf90389d62246b690706630248bf41daa75cd31f86",
    "gametest": "b67208048ba264868698526c583dda7de45e16242110a0fab473569d8cde16cd",
    "api": "a75b5fe80b58778b8fb871031fb60c829ff7f05d78880e1b8f5ae9eac5af8892",
    "cee_api": "d5792f888ddd4b72ef127d7dcfe8948ed2dcdcf9002f196ae974b8364dd3360a",
    "example": "17ef99aa7fb06acab09efb67badd3b27aff30250167049177d952ee86b46fcef",
    "upstream_example": "4a412dcc1bdc887b267588aa1f75b397403f9ce72aa1afa8076dec7b52aaa9b6",
    "maven_repository": "ee4df01094cd5988c2cb056cbe480105dad3a99b2ca5f0e07d0bb907c95b7fc4",
    "api_sources": "1862a8763d1687e785b3928c92c64c4cb797d9183a853f9e0f45f25f4102f55b",
    "api_javadoc": "612ed68dbf0ec653babcae60f567e1656502922ac4e20f92f4159fc487e04a33",
    "cee_api_sources": "00e2e53fa240830a8d2d7e9ecb35449651a88c0da88067003e69da41f13b9f34",
    "cee_api_javadoc": "3c476d45a89647950dad9799fb6d61651245f0034f34e96e1eb6e808b581c4a6",
    "example_sources": "c24e9ec18778e39eee2191a1e5150ac73829b85bdbad9aa3c6f6c4ee86df7f6a",
    "upstream_example_sources": "b54ad90a618865072b7541ac7a02f37309c866a7e7b741e2aa5392a390c14808"
}
WORLDS = {
    "stationary_yard": "bbb788183b0d8cc1ee276710415d6795b7fac7ee06163ef0442032a9a663f68f",
    "base_workshop_world": "ab82f66b92694e33b449dbdc1f372d3f4d59e1ec1e3574cbb9dfb77a475ef7ef",
    "pinout_workshop_world": "f96c17ec6dfb9e51d14e93ee54c02ea4c46a45c19ed65a9b0e2b3a50cf0f052a"
}
CATALOG = '290625e4b79f69f694eb510d89688b7f8d6605acbdb81264affae169757c3cf1'
HEADLESS_ARTIFACTS = {
    "runtime": "961224d1523eb6baac4e4fbf90389d62246b690706630248bf41daa75cd31f86",
    "api": "a75b5fe80b58778b8fb871031fb60c829ff7f05d78880e1b8f5ae9eac5af8892",
    "cee_api": "d5792f888ddd4b72ef127d7dcfe8948ed2dcdcf9002f196ae974b8364dd3360a",
    "example": "17ef99aa7fb06acab09efb67badd3b27aff30250167049177d952ee86b46fcef",
    "upstream_example": "4a412dcc1bdc887b267588aa1f75b397403f9ce72aa1afa8076dec7b52aaa9b6",
    "reference": "4cd11df329e30f18f45b8fcedaae3a17db06fbbdd75407c96764ff1506bee879",
    "gametest": "b67208048ba264868698526c583dda7de45e16242110a0fab473569d8cde16cd",
    "computercraft": "bf8dd119701560ea60085cf8c1076d32ffc99a1be5f8b99f6f3b174a88a208f8",
    "pinout": "d31c19c3c8aefb512922bf8086146127cad7ef9100d929a8fddcc2ab133fdd4a",
    "gauged": "070870134990b09388f99b65fbcd7f3eaa3793acc20c1acf962e9547ad78b6f9",
    "power_components": "73a130d1144f52fb94e6d7ed70c89692a2f7b7ad0476a4cfb81cde47a40261fd",
    "cee_runtime": "71916b60d3eb000b2b766b410e6dc5af58dbf3f1ff7da40080f3ee8d950393d7"
}
NOTES = '8a1c1fd5cd9124b97ef9577a967e31b93de985b21d0af73b27467633a854de82'

COHORT_SHA = '064c3fbd6b874e43c091211a17daf988291191eec63e3317d3ca01aa6cd948e2'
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

def validate_fresh_reports(reports, api):
    api.require(len(reports) == 8 and all(
        r.get('status') == 'passed' and 'reuse' not in r
        and r.get('source_sha') == RUNTIME_SOURCE and r.get('launcher_source_sha') == RUNTIME_SOURCE
        and r.get('ci', {}).get('GITHUB_RUN_ID') == '52415829024'
        and r.get('ci', {}).get('GITHUB_RUN_ATTEMPT') == '1'
        and r.get('ci', {}).get('GITHUB_SHA') == RUNTIME_SOURCE for r in reports),
        'Eight fresh reports from the exact accepted run and source are required')


def record(manifest, root, api):
    api.require(manifest.get('wwpg_version') == VERSION and manifest.get('api_version') == '1.0.0',
                'Headless alpha exception applies only to 0.2.17-dev.cee120.1')
    api.require(set(manifest.get('artifacts', {})) == set(ARTIFACTS) and
                all(manifest['artifacts'][role]['sha256'] == digest for role, digest in ARTIFACTS.items()),
                'Headless alpha requires the exact tested player, companion and SDK payloads')
    value = api.read(api.locked_file(manifest['alpha_release_exception'], root))
    api.require(value.get('schema') == 1 and value.get('scope') == 'cee120-0217-headless-alpha-1'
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
                and len(cohort.get('reports', [])) == 8, 'All eight fresh headless reports are required')
    api.require(manifest['headless_acceptance']['sha256'] == COHORT_SHA,
                'The exact validated fresh headless cohort is required')
    paths = [api.locked_file(item, root) for item in cohort['reports']]
    reports = [api.read(path) for path in paths]
    validate_fresh_reports(reports, api)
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
                api.require(job['platform'] not in units and count == 166, 'Each OS requires all 166 passing JVM tests')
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
    api.require(units == {'windows-latest': 166, 'ubuntu-24.04': 166}, 'Both operating-system preparations are required')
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
