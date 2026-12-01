#!/usr/bin/env python3
"""Checks a running Anthias Android device against Anthias's /api/v2 contract.

Replays the calls an Anthias multi-screen controller makes when it
publishes (src/anthias_server/controller/{client,mirror}.py in
Screenly/Anthias), then the edge cases of the asset serializers.

    adb forward tcp:18000 tcp:8000
    python3 scripts/v2_contract_test.py http://localhost:18000 path/to/video.mp4 path/to/image.png

It creates and deletes its own assets; existing ones are left alone.
With sign-in on, set ANTHIAS_AUTH=user:password. Needs `requests`.
"""

import os
import sys
import uuid

import requests

BASE = sys.argv[1].rstrip('/') + '/api/v2'
VIDEO, IMAGE = sys.argv[2], sys.argv[3]
S = requests.Session()
if os.environ.get('ANTHIAS_AUTH'):
    S.auth = tuple(os.environ['ANTHIAS_AUTH'].split(':', 1))
CHUNK = 8 * 1024 * 1024  # controller/client.py UPLOAD_CHUNK_BYTES
RUN = uuid.uuid4().hex[:6]  # keeps names unique, so leftovers of an earlier run don't matter

failures = []
created = []


def check(name, cond, detail=''):
    print(('PASS ' if cond else 'FAIL ') + name + (f' -- {detail}' if detail and not cond else ''))
    if not cond:
        failures.append(name)


def upload(path, filename, chunk=CHUNK):
    """controller/client.py NodeClient.upload_file, verbatim in behaviour."""
    size = os.path.getsize(path)
    upload_id, result = None, None
    with open(path, 'rb') as f:
        offset = 0
        while offset < size:
            data = f.read(chunk)
            end = offset + len(data) - 1
            headers = {'Content-Range': f'bytes {offset}-{end}/{size}'}
            if upload_id:
                headers['X-Upload-Id'] = upload_id
            r = S.post(f'{BASE}/file_asset', files={'file_upload': (filename, data, 'application/octet-stream')}, headers=headers)
            if r.status_code != 200:
                return r
            result = r
            upload_id = r.json().get('upload_id') or upload_id
            offset += len(data)
    return result


def spec(name, mimetype, uri, **extra):
    """controller/mirror.py build_manifest's spec for one asset."""
    body = {
        'name': name, 'uri': uri, 'mimetype': mimetype,
        'start_date': '2020-01-01T00:00:00+00:00', 'end_date': '2099-01-01T00:00:00+00:00',
        'duration': 10, 'is_enabled': True, 'nocache': False,
        'skip_asset_check': False, 'skip_ssl_verify': False,
        'play_days': [1, 2, 3, 4, 5, 6, 7], 'play_time_from': None, 'play_time_to': None,
        'refresh_interval_s': 0, 'custom_headers': {},
        'interactive': False, 'idle_timeout_s': 60, 'allowed_sites': [], 'touch_home': False,
    }
    body.update(extra)
    return body


# ---- publish, as a controller does it -------------------------------------

r = S.get(f'{BASE}/assets')
check('GET /assets is a list', r.status_code == 200 and isinstance(r.json(), list))
before = {a['asset_id'] for a in r.json()}

# Several pieces even for a small file; the controller's own 8 MiB for a large one.
up = upload(VIDEO, 'clip.mp4', chunk=CHUNK if os.path.getsize(VIDEO) > 2 * CHUNK else 64 * 1024)
check('chunked video upload', up is not None and up.status_code == 200, up.text if up is not None else '')
info = up.json()
check('upload reply has uri, ext, upload_id', {'uri', 'ext', 'upload_id'} <= info.keys(), info)
check('ext is .mp4', info.get('ext') == '.mp4', info)

r = S.post(f'{BASE}/assets', json={**spec('Mirror clip', 'video', info['uri'], duration=0), 'ext': info['ext']})
check('create uploaded video with duration 0 -> 201', r.status_code == 201, r.text)
video = r.json()
created.append(video['asset_id'])
check('video duration measured on device', video.get('duration', 0) > 0, video)
check('file renamed to <asset_id><ext>', video['uri'].endswith(video['asset_id'] + '.mp4'), video['uri'])

up = upload(IMAGE, 'pic.png')
r = S.post(f'{BASE}/assets', json={**spec('Mirror pic', 'image', up.json()['uri'], duration=8), 'ext': up.json()['ext']})
check('create image -> 201', r.status_code == 201, r.text)
image = r.json()
created.append(image['asset_id'])

r = S.post(f'{BASE}/assets', json=spec(f'Mirror page {RUN}', 'webpage', 'https://example.com/?a=1&amp;b=2',
                                               refresh_interval_s=120, custom_headers={'X-Token': 'abc'},
                                               play_time_from='22:00', play_time_to='06:00', play_days=[5, 6]))
check('create webpage -> 201', r.status_code == 201, r.text)
page = r.json()
created.append(page['asset_id'])
check('&amp; unescaped in uri', page.get('uri') == 'https://example.com/?a=1&b=2', page.get('uri'))
check('refresh_interval_s and custom_headers round-trip',
      page.get('refresh_interval_s') == 120 and page.get('custom_headers') == {'X-Token': 'abc'}, page)
check('times normalised to HH:MM:SS', page.get('play_time_from') == '22:00:00' and page.get('play_time_to') == '06:00:00', page)

r = S.post(f'{BASE}/assets', json=spec(f'Mirror page {RUN}', 'webpage', 'https://example.org'))
created.append(r.json()['asset_id'])
check('duplicate name gets a suffix', r.json().get('name') == f'Mirror page {RUN}-1', r.json().get('name'))

# PATCH with the controller's patch_body (no duration for an uploaded video)
patch = {k: v for k, v in spec('Mirror clip (renamed)', 'video', '').items()
         if k in ('name', 'start_date', 'end_date', 'is_enabled', 'nocache', 'skip_asset_check', 'skip_ssl_verify',
                  'play_days', 'play_time_from', 'play_time_to', 'refresh_interval_s', 'custom_headers',
                  'interactive', 'idle_timeout_s', 'allowed_sites', 'touch_home')}
r = S.patch(f"{BASE}/assets/{video['asset_id']}", json=patch)
check('PATCH video -> 200', r.status_code == 200 and r.json().get('name') == 'Mirror clip (renamed)', r.text)
r = S.patch(f"{BASE}/assets/{video['asset_id']}", json={'duration': 999})
check('duration of a video is not overridden', r.json().get('duration') == video['duration'], r.text)

r = S.post(f'{BASE}/assets/order', json={'ids': ','.join([page['asset_id'], image['asset_id'], video['asset_id']])})
check('POST /assets/order -> 204', r.status_code == 204, r.text)
order = {a['asset_id']: a['play_order'] for a in S.get(f'{BASE}/assets').json()}
check('order applied', order[page['asset_id']] == 0 and order[image['asset_id']] == 1 and order[video['asset_id']] == 2, order)

# 1970 window the controller sends for an asset without dates
r = S.patch(f"{BASE}/assets/{image['asset_id']}", json={'start_date': '1970-01-01T00:00:00+00:00', 'end_date': '1970-01-01T00:00:01+00:00'})
check('never-window makes the asset inactive', r.status_code == 200 and r.json()['is_active'] is False, r.text)

# A controller compares dates to the microsecond (mirror._drifted); they must come back unrounded.
r = S.patch(f"{BASE}/assets/{page['asset_id']}", json={'start_date': '2026-07-14T16:51:46.327238+00:00'})
check('microsecond dates round-trip', r.json().get('start_date') == '2026-07-14T16:51:46.327238Z', r.json().get('start_date'))

r = S.get(f'{BASE}/info')
i = r.json()
check('GET /info has the health fields',
      r.status_code == 200 and {'free_space', 'memory', 'uptime', 'loadavg', 'under_voltage', 'storage', 'anthias_version', 'device_model'} <= i.keys(), i.keys())
check('free_space in filesizeformat', any(i['free_space'].endswith('\xa0' + u) for u in ('bytes', 'KB', 'MB', 'GB', 'TB')), repr(i['free_space']))
check('memory in MiB', isinstance(i['memory'].get('total'), int) and isinstance(i['memory'].get('available'), int), i['memory'])

r = S.post(f'{BASE}/display/on')
check('display power answers 503 (no CEC)', r.status_code == 503 and 'message' in r.json(), r.text)
r = S.get(f'{BASE}/assets/control/next')
check('control next -> "Asset switched"', r.status_code == 200 and r.json() == 'Asset switched', r.text)
r = S.get(f'{BASE}/assets/control/previous')
check('control previous -> 200', r.status_code == 200, r.text)
r = S.get(f"{BASE}/assets/control/asset&{video['asset_id']}")
check('control asset&id -> 200', r.status_code == 200, r.text)
r = S.get(f"{BASE}/assets/control/asset&{image['asset_id']}")
check('control asset&id of an inactive asset -> 404', r.status_code == 404, r.text)
r = S.get(f'{BASE}/assets/control/asset&does-not-exist')
check('control asset&unknown -> 404', r.status_code == 404, r.text)
r = S.get(f'{BASE}/assets/control/sideways')
check('control unknown command -> 400', r.status_code == 400, r.text)

# ---- touch: interactive pages and touch to start ---------------------------

check('touch defaults on an image',
      (image.get('interactive'), image.get('idle_timeout_s'), image.get('allowed_sites'), image.get('touch_home'))
      == (False, 60, [], False), image)
r = S.post(f'{BASE}/assets', json=spec(f'Kiosk {RUN}', 'webpage', 'https://example.com/kiosk', interactive=True,
                                       idle_timeout_s=90, allowed_sites=['Booking.example.com', '*.maps.example.com'],
                                       touch_home=True))
check('create interactive touch home page -> 201', r.status_code == 201, r.text)
kiosk = r.json()
created.append(kiosk['asset_id'])
check('touch fields round-trip, sites canonical',
      (kiosk.get('interactive'), kiosk.get('idle_timeout_s'), kiosk.get('allowed_sites'), kiosk.get('touch_home'))
      == (True, 90, ['booking.example.com', '*.maps.example.com'], True), kiosk)
check('touch settings live in metadata', kiosk['metadata'].get('interactive') is True, kiosk['metadata'])

r = S.post(f'{BASE}/assets', json=spec(f'Kiosk two {RUN}', 'webpage', 'https://example.com/two', interactive=True))
kiosk2 = r.json()
created.append(kiosk2['asset_id'])
r = S.patch(f"{BASE}/assets/{kiosk2['asset_id']}", json={'touch_home': True})
check('touch_home moves to the other asset', r.status_code == 200 and r.json().get('touch_home') is True, r.text)
check('only one touch home asset', S.get(f"{BASE}/assets/{kiosk['asset_id']}").json().get('touch_home') is False)
r = S.patch(f"{BASE}/assets/{kiosk2['asset_id']}", json={'interactive': False})
check('not interactive any more -> not touch home', r.json().get('touch_home') is False and r.json().get('interactive') is False, r.text)

r = S.patch(f"{BASE}/assets/{page['asset_id']}", json={'touch_home': True})
check('touch_home on a non-interactive page refused', r.status_code == 400 and 'touch_home' in r.json(), r.text)
r = S.patch(f"{BASE}/assets/{image['asset_id']}", json={'interactive': True, 'touch_home': True})
check('touch_home on an image refused', r.status_code == 400 and 'touch_home' in r.json(), r.text)
r = S.patch(f"{BASE}/assets/{kiosk['asset_id']}", json={'idle_timeout_s': 4})
check('idle_timeout_s below 5 refused', r.status_code == 400 and 'idle_timeout_s' in r.json(), r.text)
r = S.patch(f"{BASE}/assets/{kiosk['asset_id']}", json={'idle_timeout_s': 3601})
check('idle_timeout_s above 3600 refused', r.status_code == 400 and 'idle_timeout_s' in r.json(), r.text)
r = S.patch(f"{BASE}/assets/{kiosk['asset_id']}", json={'allowed_sites': ['not valid']})
check('invalid allowed site refused', r.status_code == 400 and 'allowed_sites' in r.json(), r.text)

# ---- edge cases of the serializers -----------------------------------------

r = S.post(f'{BASE}/assets', json={'name': 'x'})
check('missing fields -> 400 per field', r.status_code == 400 and 'uri' in r.json() and 'start_date' in r.json(), r.text)
r = S.post(f'{BASE}/assets', json=spec('bad', 'webpage', 'ftp://example.com'))
check('ftp URL refused', r.status_code == 400 and 'uri' in r.json(), r.text)
r = S.post(f'{BASE}/assets', json=spec('bad', 'image', '/etc/hosts'))
check('file outside the asset dir refused', r.status_code == 400 and 'uri' in r.json(), r.text)
r = S.post(f'{BASE}/assets', json=spec('bad', 'webpage', 'https://example.com', play_time_from='10:00'))
check('half a time window refused', r.status_code == 400 and 'play_time_to' in r.json(), r.text)
r = S.post(f'{BASE}/assets', json=spec('bad', 'webpage', 'https://example.com', play_days=[]))
check('empty play_days refused', r.status_code == 400 and 'play_days' in r.json(), r.text)
r = S.post(f'{BASE}/assets', json=spec('bad', 'webpage', 'https://example.com', play_days=[0]))
check('play_days 0 refused', r.status_code == 400 and 'play_days' in r.json(), r.text)
r = S.post(f'{BASE}/assets', json=spec('bad', 'webpage', 'https://example.com', custom_headers={'Bad Header': 'x'}))
check('invalid header name refused', r.status_code == 400 and 'custom_headers' in r.json(), r.text)
r = S.post(f'{BASE}/assets', json=spec('bad', 'video', 'https://example.com/v.mp4', duration=5))
check('video with non-zero duration refused', r.status_code == 400, r.text)
r = S.put(f"{BASE}/assets/{page['asset_id']}", json={'name': 'only name'})
check('PUT needs every required field', r.status_code == 400 and 'start_date' in r.json(), r.text)
r = S.get(f'{BASE}/assets/does-not-exist')
check('unknown asset -> 404', r.status_code == 404, r.text)
r = S.post(f'{BASE}/file_asset', files={'file_upload': ('notes.txt', b'hello', 'text/plain')})
check('non-media upload refused', r.status_code == 400 and 'file_upload' in r.json(), r.text)
r = S.post(f'{BASE}/file_asset', files={'file_upload': ('fake.mp4', b'not a video at all', 'video/mp4')})
check('undecodable video refused', r.status_code == 400 and 'file_upload' in r.json(), r.text)
r = S.post(f'{BASE}/file_asset', files={'file_upload': ('a.png', b'1234', 'image/png')}, headers={'Content-Range': 'bytes 0-9/10'})
check('chunk length mismatch refused', r.status_code == 400 and 'Content-Range' in r.json(), r.text)

r = S.get(f"{BASE}/assets/{image['asset_id']}/content")
c = r.json()
check('content envelope for a file', c.get('type') == 'file' and len(c.get('content', '')) > 0, str(c)[:200])
r = S.get(f"{BASE}/assets/{page['asset_id']}/content")
check('content envelope for a URL', r.json() == {'type': 'url', 'url': page['uri']}, r.text)
r = S.get(f"{BASE}/assets/{video['asset_id']}/media", headers={'Range': 'bytes=0-99'})
check('media supports Range', r.status_code == 206 and len(r.content) == 100, r.status_code)

r = S.get(f'{BASE}/device_settings')
check('GET /device_settings', r.status_code == 200 and 'default_duration' in r.json() and 'auth_backend' in r.json(), r.text)
r = S.patch(f'{BASE}/device_settings', json={'screen_rotation': 45})
check('bad rotation refused', r.status_code == 400, r.text)
r = S.patch(f'{BASE}/device_settings', json={'show_splash': True})
check('unsupported Anthias setting accepted', r.status_code == 200 and r.json().get('message'), r.text)

# ---- clean up ----------------------------------------------------------------

for asset_id in created:
    r = S.delete(f'{BASE}/assets/{asset_id}')
    check(f'DELETE {asset_id} -> 204', r.status_code == 204, r.text)
after = {a['asset_id'] for a in S.get(f'{BASE}/assets').json()}
check('only our assets were removed', after == before, after ^ before)

print(f'\n{len(failures)} failure(s)')
sys.exit(1 if failures else 0)
