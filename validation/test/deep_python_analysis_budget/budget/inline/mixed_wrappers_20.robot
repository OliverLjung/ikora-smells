*** Settings ***
Library    flag.py
Variables    data.yaml
Variables    data.json
*** Test Cases ***
mixed_wrappers 20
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
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 9
    Run Keyword If    ${flag}    Helper 9
Helper 9
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 10
    Run Keyword If    ${flag}    Helper 10
Helper 10
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 11
    Run Keyword If    ${flag}    Helper 11
Helper 11
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 12
    Run Keyword If    ${flag}    Helper 12
Helper 12
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 13
    Run Keyword If    ${flag}    Helper 13
Helper 13
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 14
    Run Keyword If    ${flag}    Helper 14
Helper 14
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 15
    Run Keyword If    ${flag}    Helper 15
Helper 15
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 16
    Run Keyword If    ${flag}    Helper 16
Helper 16
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 17
    Run Keyword If    ${flag}    Helper 17
Helper 17
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 18
    Run Keyword If    ${flag}    Helper 18
Helper 18
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 19
    Run Keyword If    ${flag}    Helper 19
Helper 19
    ${flag}    Probe Flag
    Run Keyword If    ${flag}    Helper 20
    Run Keyword If    ${flag}    Helper 20
Helper 20
    No Operation
