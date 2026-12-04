"""관리자 모드 비밀번호의 솔트와 해시를 만든다.

사용법:
    python tools/make_admin_hash.py

출력된 두 줄을 driver-app/local.properties에 붙여 넣는다 (local.properties는 저장소에 올라가지 않는다).
    ADMIN_SALT=...
    ADMIN_HASH=...

해시 방식은 AdminAuth.java와 같다.
    h = SHA256(salt + pw), 그 뒤 20000번 반복해서 h = SHA256(h + pw)
"""
import getpass
import hashlib
import secrets

ROUNDS = 20000


def make_hash(pw: str, salt: str) -> str:
    pw_b = pw.encode("utf-8")
    h = hashlib.sha256(salt.encode("utf-8") + pw_b).digest()
    for _ in range(ROUNDS):
        h = hashlib.sha256(h + pw_b).digest()
    return h.hex()


if __name__ == "__main__":
    pw = getpass.getpass("관리자 비밀번호: ")
    again = getpass.getpass("한 번 더: ")
    if pw != again:
        raise SystemExit("두 번 입력한 비밀번호가 다릅니다.")
    salt = secrets.token_hex(8)
    print(f"ADMIN_SALT={salt}")
    print(f"ADMIN_HASH={make_hash(pw, salt)}")
