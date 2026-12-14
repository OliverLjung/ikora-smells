*** Settings ***
Library          OperatingSystem

*** Test Cases ***
P4 Sixteen Sequential Branches Overwrite Same Variable
    ${cond}    Get Environment Variable    COND    default=no
    ${acc}    Set Variable    ProbeA
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    IF    '${cond}' == 'yes'
        ${acc}    Set Variable    ProbeA
    ELSE
        ${acc}    Set Variable    ProbeB
    END
    Run Keyword    ${acc}

*** Keywords ***
ProbeA
    No Operation

ProbeB
    No Operation
