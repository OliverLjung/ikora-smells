*** Settings ***
Library    flag.py
Variables    data.yaml
Variables    data.json
*** Test Cases ***
mixed_wrappers 8
    ${target}    Set Variable    ${TARGET}
    Helper 0
    Run Keyword    ${target}
*** Keywords ***
Target Action
    No Operation
Helper 0
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 1
    Run Keyword If    ${flag}    Helper 1
Helper 1
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 2
    Run Keyword If    ${flag}    Helper 2
Helper 2
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 3
    Run Keyword If    ${flag}    Helper 3
Helper 3
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 4
    Run Keyword If    ${flag}    Helper 4
Helper 4
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 5
    Run Keyword If    ${flag}    Helper 5
Helper 5
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 6
    Run Keyword If    ${flag}    Helper 6
Helper 6
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 7
    Run Keyword If    ${flag}    Helper 7
Helper 7
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 8
    Run Keyword If    ${flag}    Helper 8
Helper 8
    No Operation
