"""Owner-approved graphical exception for one exact alpha; full headless remains mandatory."""
import hashlib
import json
import re
import xml.etree.ElementTree as ET

VERSION = '0.2.15-dev.cee120.1'
RUNTIME_SOURCE = 'e24c04424311327c2daf081dc510cf62c3848cce'
AUTHORIZATION = 'those notes look good, i approve the headless-only alpha exception for this exact build, go ahead and publish 0.2.15-dev.cee120.1'
ARTIFACTS = {
    "runtime": "f4c633f6c4f510c508f48ed158197b55d3e493123b82cd1249d94ba126f4a182",
    "gametest": "198ed718e533e0837279fc43fe0db3e64a258ffc25181824742a3cb850fdf3a4",
    "api": "a75b5fe80b58778b8fb871031fb60c829ff7f05d78880e1b8f5ae9eac5af8892",
    "cee_api": "d5792f888ddd4b72ef127d7dcfe8948ed2dcdcf9002f196ae974b8364dd3360a",
    "example": "17ef99aa7fb06acab09efb67badd3b27aff30250167049177d952ee86b46fcef",
    "upstream_example": "4a412dcc1bdc887b267588aa1f75b397403f9ce72aa1afa8076dec7b52aaa9b6",
    "maven_repository": "e2ebc5790bc1d2661830537effa35dbe320c98ebd5be9b55a245eb03a3f0e903",
    "api_sources": "1862a8763d1687e785b3928c92c64c4cb797d9183a853f9e0f45f25f4102f55b",
    "api_javadoc": "62d218e40aa0087f9aa1fdb5adbc6453f61931dcc3caf4290a00568a7e001099",
    "cee_api_sources": "00e2e53fa240830a8d2d7e9ecb35449651a88c0da88067003e69da41f13b9f34",
    "cee_api_javadoc": "191cef4c8c8c55300db31c378f37ea8d40b884796abf70cb86aa74cee7fed9e3",
    "example_sources": "9d2ec362a850a8881b21ee9f7129340b93fb7c47a19fb8e2c8d3ae0929100139",
    "upstream_example_sources": "430497b89c3671ea62b87acc5471d75be08a5e542b7fd49a6bf5f96a162e5715"
}
WORLDS = {
    "stationary_yard": "3b78778f7d918ffdd40397ec2a37a391dea062cf6cd6339f9e93c35e2071914a",
    "base_workshop_world": "5b7652f1a0225e8493a64665ba48b0d73b5a391100adae3c6818f0dfb0b0d0c8",
    "pinout_workshop_world": "6f7a6d70b9300a864479e62b99ccce1b58d87a2cbf759456fad42b8a32ffd494"
}
CATALOG = '0d7a4afc29291e6b007b01575eedab4d2b6b14e82319cc97854f20a48bcbca1d'
HEADLESS_ARTIFACTS = {
    "runtime": "f4c633f6c4f510c508f48ed158197b55d3e493123b82cd1249d94ba126f4a182",
    "api": "a75b5fe80b58778b8fb871031fb60c829ff7f05d78880e1b8f5ae9eac5af8892",
    "cee_api": "d5792f888ddd4b72ef127d7dcfe8948ed2dcdcf9002f196ae974b8364dd3360a",
    "example": "17ef99aa7fb06acab09efb67badd3b27aff30250167049177d952ee86b46fcef",
    "upstream_example": "4a412dcc1bdc887b267588aa1f75b397403f9ce72aa1afa8076dec7b52aaa9b6",
    "reference": "5cfe3ff29e4c3247cd1bc4b092ed1deaefb3f688ad6c1490be5f3e2322f7f9a7",
    "gametest": "198ed718e533e0837279fc43fe0db3e64a258ffc25181824742a3cb850fdf3a4",
    "computercraft": "bf8dd119701560ea60085cf8c1076d32ffc99a1be5f8b99f6f3b174a88a208f8",
    "pinout": "d31c19c3c8aefb512922bf8086146127cad7ef9100d929a8fddcc2ab133fdd4a",
    "gauged": "3798534240dc72cc34df5783c03b3a0178c6a7361a4bd198af014982606839e3",
    "power_components": "73a130d1144f52fb94e6d7ed70c89692a2f7b7ad0476a4cfb81cde47a40261fd",
    "cee_runtime": "71916b60d3eb000b2b766b410e6dc5af58dbf3f1ff7da40080f3ee8d950393d7"
}
NOTES = '42c4f17b89259713b97b92a91bd7291f7d33352b41b17b4f171d6f340436e775'


def record(manifest, root, api):
    api.require(manifest.get('wwpg_version') == VERSION and manifest.get('api_version') == '1.0.0',
                'Headless alpha exception applies only to 0.2.15-dev.cee120.1')
    api.require(set(manifest.get('artifacts', {})) == set(ARTIFACTS) and
                all(manifest['artifacts'][role]['sha256'] == digest for role, digest in ARTIFACTS.items()),
                'Headless alpha requires the exact tested player, companion and SDK payloads')
    value = api.read(api.locked_file(manifest['alpha_release_exception'], root))
    api.require(value.get('schema') == 1 and value.get('scope') == 'cee120-0215-headless-alpha-1'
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
    paths = [api.locked_file(item, root) for item in cohort['reports']]
    reports = [api.read(path) for path in paths]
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
