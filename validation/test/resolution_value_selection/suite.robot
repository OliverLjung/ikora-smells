*** Settings ***
Library          Collections
Library          OperatingSystem

*** Variables ***
&{VSTEP}      id=s1    keyword=Step Red
@{VSTEPS}     ${VSTEP}
&{VSEQ}       common=${VSTEPS}
&{VGROUP}     sequence=${VSEQ}
@{VGROUPS}    ${VGROUP}

*** Test Cases ***
M02 Name From A Loop Item Over Data Composed In The Variables Section
    Run Sequences    ${VGROUPS}

M03 Name From A Loop Item Over Lists Read With Evaluate Get
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${seq}    Create Dictionary    common=${steps}
    ${group}    Create Dictionary    sequence=${seq}
    ${groups}    Create List    ${group}
    Run Sequences Evaluated    ${groups}

M04 Name From A Loop Item Over A List Chosen In An IF ELSE IF Chain
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    Run Chosen List    ${steps}    ${steps}    ${steps}

M05 Name From A Loop Item After A Group Skipped With Continue
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${group}    Create Dictionary    steps=${steps}    enabled=${True}
    ${groups}    Create List    ${group}
    Run Enabled Groups    ${groups}

M06 Name From An Inner Loop Item Of An Enumerate With Start
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${group}    Create Dictionary    steps=${steps}
    ${groups}    Create List    ${group}
    Run Numbered Groups    ${groups}

*** Keywords ***
Run Sequences
    [Arguments]    ${groups}
    FOR    ${group}    IN    @{groups}
        ${seq}    Set Variable    ${group}[sequence]
        ${steps}    Set Variable    ${seq}[common]
        FOR    ${step}    IN    @{steps}
            Run Keyword    ${step}[keyword]
        END
    END

Run Sequences Evaluated
    [Arguments]    ${groups}
    FOR    ${group}    IN    @{groups}
        ${seq}    Evaluate    $group.get('sequence', {})
        ${steps}    Evaluate    $seq.get('common', [])
        FOR    ${step}    IN    @{steps}
            Run Keyword    ${step}[keyword]
        END
    END

Run Chosen List
    [Arguments]    ${first}    ${second}    ${third}
    ${mode}    Get Environment Variable    PROBE_MODE    none
    ${steps}    Create List
    IF    '${mode}' == 'a'
        ${steps}    Set Variable    ${first}
    ELSE IF    '${mode}' == 'b'
        ${steps}    Set Variable    ${second}
    ELSE
        ${steps}    Set Variable    ${third}
    END
    FOR    ${step}    IN    @{steps}
        Run Keyword    ${step}[keyword]
    END

Run Enabled Groups
    [Arguments]    ${groups}
    FOR    ${group}    IN    @{groups}
        ${enabled}    Set Variable    ${group}[enabled]
        IF    not ${enabled}
            CONTINUE
        END
        ${steps}    Set Variable    ${group}[steps]
        FOR    ${step}    IN    @{steps}
            Run Keyword    ${step}[keyword]
        END
    END

Run Numbered Groups
    [Arguments]    ${groups}
    FOR    ${group}    IN    @{groups}
        ${steps}    Set Variable    ${group}[steps]
        FOR    ${idx}    ${step}    IN ENUMERATE    @{steps}    start=1
            Run Keyword    ${step}[keyword]
        END
    END

Step Red
    No Operation
