*** Settings ***
Variables    vars.py
*** Test Cases ***
Python Object Attribute
    Run Keyword    ${BOX.name}
Python Object Property
    Run Keyword    ${BOX.target}
Python Simple Namespace
    Run Keyword    ${SIMPLE.name}
Python Named Tuple
    Run Keyword    ${RECORD.name}
Python Dictionary Control
    Run Keyword    ${DATA}[actual]
*** Keywords ***
Actual Keyword
    No Operation
