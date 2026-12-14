*** Settings ***
Variables        data/names.yaml
Variables        missing_one.yaml
Variables        missing_two.yaml

*** Test Cases ***
V02a Name From A Variable File Imported Next To Unreadable Siblings In The Suite
    Run Local

*** Keywords ***
Run Local
    Run Keyword    ${NAME_A}

Probe Red
    No Operation
