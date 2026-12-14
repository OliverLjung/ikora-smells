"""Stub library whose keywords are FOUND by Libdoc but return runtime values (real-environment flavour)."""


def stub_text():
    return "runtime"


def stub_parts():
    return ["Step Red", "a", "b"]


def stub_options():
    return {"Red": "1"}


def stub_flag():
    return True


def stub_action(*args, **kwargs):
    return None
