*** Settings ***
Library    flag.py
Variables    data.yaml
Variables    data.json
*** Test Cases ***
unknown_branch 12
    ${target}    Set Variable    ${TARGET}
    Helper 0
    Run Keyword    ${target}
*** Keywords ***
Target Action
    No Operation
Helper 0
    ${flag}    Probe Flag
    IF    $flag
        Helper 1
        Helper 1
    END
Helper 1
    ${flag}    Probe Flag
    IF    $flag
        Helper 2
        Helper 2
    END
Helper 2
    ${flag}    Probe Flag
    IF    $flag
        Helper 3
        Helper 3
    END
Helper 3
    ${flag}    Probe Flag
    IF    $flag
        Helper 4
        Helper 4
    END
Helper 4
    ${flag}    Probe Flag
    IF    $flag
        Helper 5
        Helper 5
    END
Helper 5
    ${flag}    Probe Flag
    IF    $flag
        Helper 6
        Helper 6
    END
Helper 6
    ${flag}    Probe Flag
    IF    $flag
        Helper 7
        Helper 7
    END
Helper 7
    ${flag}    Probe Flag
    IF    $flag
        Helper 8
        Helper 8
    END
Helper 8
    ${flag}    Probe Flag
    IF    $flag
        Helper 9
        Helper 9
    END
Helper 9
    ${flag}    Probe Flag
    IF    $flag
        Helper 10
        Helper 10
    END
Helper 10
    ${flag}    Probe Flag
    IF    $flag
        Helper 11
        Helper 11
    END
Helper 11
    ${flag}    Probe Flag
    IF    $flag
        Helper 12
        Helper 12
    END
Helper 12
    No Operation
