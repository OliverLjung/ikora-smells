*** Settings ***
Resource    inner.resource

*** Keywords ***
Outer
    # A comment within the reachable definition.
    Inner
    Log    outer

Unused Outer
    Log    unused
