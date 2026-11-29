#!/usr/bin/env python3
"""Checks sign-in on a running Anthias Android device (port 8000).

    python3 scripts/auth_test.py http://localhost:18000

Starts and ends with sign-in off. Needs `requests`.
"""

import sys

import requests

BASE = sys.argv[1].rstrip('/')
API = BASE + '/api/v2'
USER, PASSWORD, NEW_PASSWORD = 'operator', 'Correct-Horse-7', 'Battery-Staple-9'
failures = []


def check(name, cond, detail=''):
    print(('PASS ' if cond else 'FAIL ') + name + (f' -- {detail}' if detail and not cond else ''))
    if not cond:
        failures.append(name)


anon = requests.Session()
r = anon.get(API + '/auth/status').json()
check('starts with sign-in off', r == {'enabled': False, 'authenticated': True, 'username': ''}, r)
check('API open while off', anon.get(API + '/assets').status_code == 200)
r = anon.post(API + '/management/join', json={'join_info': 'anthias-join:x'})
check('joining a controller needs sign-in on', r.status_code == 400 and 'authentication' in r.text.lower(), r.text)

r = anon.patch(API + '/device_settings', json={'auth_backend': 'auth_basic', 'username': USER, 'password': 'short', 'password_2': 'short'})
check('weak password refused', r.status_code == 400 and 'short' in r.text, r.text)
r = anon.patch(API + '/device_settings', json={'auth_backend': 'auth_basic', 'username': USER, 'password': PASSWORD, 'password_2': 'other-pass-1'})
check('mismatched confirmation refused', r.status_code == 400, r.text)
r = anon.patch(API + '/device_settings', json={'auth_backend': 'auth_basic', 'username': USER, 'password': PASSWORD, 'password_2': PASSWORD})
check('turn sign-in on', r.status_code == 200, r.text)

check('API closed without credentials', anon.get(API + '/assets').status_code == 401)
check('settings closed without credentials', anon.get(API + '/device_settings').status_code == 401)
check('the UI page itself still loads (it shows the sign-in form)', anon.get(BASE + '/').status_code == 200)
check('live updates (/ws) closed without credentials', anon.get(BASE + '/ws').status_code == 401)
r = anon.get(API + '/auth/status').json()
check('status says sign-in needed', r['enabled'] and not r['authenticated'], r)

check('wrong password refused', anon.post(API + '/auth/login', json={'username': USER, 'password': 'nope-nope-1'}).status_code == 401)
check('wrong username refused', anon.post(API + '/auth/login', json={'username': 'root', 'password': PASSWORD}).status_code == 401)

browser = requests.Session()
r = browser.post(API + '/auth/login', json={'username': USER, 'password': PASSWORD})
check('sign in', r.status_code == 200 and 'anthias_session' in browser.cookies, r.text)
cookie = r.headers.get('Set-Cookie', '')
check('session cookie is HttpOnly and SameSite=Strict', 'HttpOnly' in cookie and 'SameSite=Strict' in cookie, cookie)
check('API open with the session', browser.get(API + '/assets').status_code == 200)
r = browser.get(API + '/device_settings').json()
check('settings report auth_basic and the username', r.get('auth_backend') == 'auth_basic' and r.get('username') == USER, r)

basic = requests.Session()
basic.auth = (USER, PASSWORD)
check('API open with HTTP Basic', basic.get(API + '/assets').status_code == 200)
check('wrong HTTP Basic refused', requests.get(API + '/assets', auth=(USER, 'wrong-pass-2')).status_code == 401)

r = browser.patch(API + '/device_settings', json={'password': NEW_PASSWORD, 'password_2': NEW_PASSWORD})
check('changing the password needs the current one', r.status_code == 400 and 'current password' in r.text, r.text)
r = browser.patch(API + '/device_settings', json={'password': NEW_PASSWORD, 'password_2': NEW_PASSWORD, 'current_password': PASSWORD})
check('change the password', r.status_code == 200, r.text)
check('the change ends existing sessions', browser.get(API + '/assets').status_code == 401)
check('the old password no longer works', requests.get(API + '/assets', auth=(USER, PASSWORD)).status_code == 401)
basic.auth = (USER, NEW_PASSWORD)
check('the new password works', basic.get(API + '/assets').status_code == 200)

r = browser.post(API + '/auth/login', json={'username': USER, 'password': NEW_PASSWORD})
r = browser.post(API + '/auth/logout')
check('sign out ends the session', browser.get(API + '/assets').status_code == 401)

r = basic.patch(API + '/device_settings', json={'auth_backend': ''})
check('turning sign-in off needs the current password', r.status_code == 400, r.text)
r = basic.patch(API + '/device_settings', json={'auth_backend': '', 'current_password': NEW_PASSWORD})
check('turn sign-in off', r.status_code == 200, r.text)
check('API open again', anon.get(API + '/assets').status_code == 200)

print(f'\n{len(failures)} failure(s)')
sys.exit(1 if failures else 0)
