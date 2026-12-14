"""Neutral local library for the round 12 fixtures (values are only known at run time)."""
import os


def helper_value(*args, **kwargs):
    return os.environ.get("R12_SAMPLE", "fallback")


def helper_target(*args, **kwargs):
    return None
