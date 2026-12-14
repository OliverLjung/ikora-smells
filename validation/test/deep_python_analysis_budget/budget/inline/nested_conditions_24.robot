*** Settings ***
Library    flag.py
Variables    data.yaml
Variables    data.json
*** Test Cases ***
nested_conditions 24
    ${target}    Set Variable    ${TARGET}
    Helper 0
    Run Keyword    ${target}
*** Keywords ***
Target Action
    No Operation
Helper 0
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 1
        ELSE
            Helper 1
        END
    END
Helper 1
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 2
        ELSE
            Helper 2
        END
    END
Helper 2
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 3
        ELSE
            Helper 3
        END
    END
Helper 3
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 4
        ELSE
            Helper 4
        END
    END
Helper 4
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 5
        ELSE
            Helper 5
        END
    END
Helper 5
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 6
        ELSE
            Helper 6
        END
    END
Helper 6
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 7
        ELSE
            Helper 7
        END
    END
Helper 7
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 8
        ELSE
            Helper 8
        END
    END
Helper 8
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 9
        ELSE
            Helper 9
        END
    END
Helper 9
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 10
        ELSE
            Helper 10
        END
    END
Helper 10
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 11
        ELSE
            Helper 11
        END
    END
Helper 11
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 12
        ELSE
            Helper 12
        END
    END
Helper 12
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 13
        ELSE
            Helper 13
        END
    END
Helper 13
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 14
        ELSE
            Helper 14
        END
    END
Helper 14
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 15
        ELSE
            Helper 15
        END
    END
Helper 15
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 16
        ELSE
            Helper 16
        END
    END
Helper 16
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 17
        ELSE
            Helper 17
        END
    END
Helper 17
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 18
        ELSE
            Helper 18
        END
    END
Helper 18
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 19
        ELSE
            Helper 19
        END
    END
Helper 19
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 20
        ELSE
            Helper 20
        END
    END
Helper 20
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 21
        ELSE
            Helper 21
        END
    END
Helper 21
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 22
        ELSE
            Helper 22
        END
    END
Helper 22
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 23
        ELSE
            Helper 23
        END
    END
Helper 23
    ${flag}    Probe Flag
    IF    $flag
        IF    $flag
            Helper 24
        ELSE
            Helper 24
        END
    END
Helper 24
    No Operation
