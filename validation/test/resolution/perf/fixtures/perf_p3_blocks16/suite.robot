*** Settings ***
Library          OperatingSystem

*** Test Cases ***
P3 Sixteen Sequential Branches Append To Same Variable
    ${cond}    Get Environment Variable    COND    default=no
    ${acc}    Set Variable    Probe
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ${acc}A
    ELSE
        ${acc}    Set Variable    ${acc}B
    END
    Run Keyword    ${acc}

*** Keywords ***
Probe${tail}
    No Operation
