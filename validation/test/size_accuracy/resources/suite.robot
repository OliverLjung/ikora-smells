*** Settings ***
Resource    outer.resource

*** Test Cases ***
Repeated Resource Calls
    Outer
    Outer

Two Resource Entries
    Outer
    Inner

No Resource Calls
    No Operation
