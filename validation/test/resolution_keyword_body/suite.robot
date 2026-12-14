*** Settings ***
Library          Collections

*** Variables ***
&{WSTEP}      id=s1    keyword=Step Red
@{WSTEPS}     ${WSTEP}
&{WSEQ}       common=${WSTEPS}

*** Test Cases ***
N01 Name Read By Evaluate From A Loop Item
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    Run Name Read By Evaluate    ${steps}

N01a Name Read By Item Access From A Loop Item
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    Run Name Read By Access    ${steps}

N01b Name Read By Evaluate From A Dictionary Outside A Loop
    ${one}    Create Dictionary    keyword=Step Red
    ${name}    Evaluate    $one.get('keyword', '')
    Run Keyword    ${name}

N02 Name From A Loop Item With An Expanded Dictionary Changed In The Loop
    ${one}    Create Dictionary    keyword=Step Arg
    ${steps}    Create List    ${one}
    Run With Changed Arguments    ${steps}

N02a Name From A Loop Item With An Expanded Dictionary Not Changed
    ${one}    Create Dictionary    keyword=Step Arg
    ${steps}    Create List    ${one}
    Run With Plain Arguments    ${steps}

N02b Name From A Loop Item With A Dictionary Changed But Not Expanded
    ${one}    Create Dictionary    keyword=Step Arg
    ${steps}    Create List    ${one}
    Run With Changed Unused Arguments    ${steps}

N03 Call Assigned In One Branch And Plain In The Other With The Branch From A Read List
    ${one}    Create Dictionary    keyword=Step Value
    ${steps}    Create List    ${one}
    Run Assigned Or Plain    ${steps}

N03a Plain Call Only
    ${one}    Create Dictionary    keyword=Step Value
    ${steps}    Create List    ${one}
    Run Plain Only    ${steps}

N03b Assigned Call Only
    ${one}    Create Dictionary    keyword=Step Value
    ${steps}    Create List    ${one}
    Run Assigned Only    ${steps}

N04 Name Assigned From A Loop Item Before Several Unmodelled Keywords
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    Run After Statements    ${steps}

N04a Name Assigned From A Loop Item After The Same Keywords
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    Run Assigned After Statements    ${steps}

N04b Name Assigned From A Loop Item With No Keyword In Between
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    Run Without Statements    ${steps}

N10 Name From A Loop Item Over A List Of Dictionaries From The Variables Section
    Run Name Read By Access    ${WSTEPS}

N11 Name From Nested Variables Section Data Without A Loop
    Run Keyword    ${WSEQ}[common][0][keyword]

*** Keywords ***
Run Name Read By Evaluate
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        ${name}    Evaluate    $step.get('keyword', '')
        Run Keyword    ${name}
    END

Run Name Read By Access
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        Run Keyword    ${step}[keyword]
    END

Run With Changed Arguments
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        ${args}    Create Dictionary
        Set To Dictionary    ${args}    value=1
        Run Keyword    ${step}[keyword]    &{args}
    END

Run With Plain Arguments
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        ${args}    Create Dictionary    value=1
        Run Keyword    ${step}[keyword]    &{args}
    END

Run With Changed Unused Arguments
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        ${args}    Create Dictionary
        Set To Dictionary    ${args}    value=1
        Run Keyword    ${step}[keyword]
    END

Run Assigned Or Plain
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        ${outs}    Evaluate    $step.get('output', [])
        IF    ${outs} != @{EMPTY}
            ${result}    Run Keyword    ${step}[keyword]
        ELSE
            Run Keyword    ${step}[keyword]
        END
    END

Run Plain Only
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        Run Keyword    ${step}[keyword]
    END

Run Assigned Only
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        ${result}    Run Keyword    ${step}[keyword]
    END

Run After Statements
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        Log    ${name}
        ${keys}    Get Dictionary Keys    ${step}
        ${args}    Create Dictionary
        Run Keyword    ${name}
    END

Run Assigned After Statements
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        Log    ${step}
        ${keys}    Get Dictionary Keys    ${step}
        ${args}    Create Dictionary
        ${name}    Set Variable    ${step}[keyword]
        Run Keyword    ${name}
    END

Run Without Statements
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        Run Keyword    ${name}
    END

Step Red
    No Operation

Step Arg
    [Arguments]    ${value}=0
    No Operation

Step Value
    RETURN    1
