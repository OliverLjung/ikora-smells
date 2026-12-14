*** Settings ***
Library          Collections
Library          stub_lib.py
Resource         helper.resource

*** Test Cases ***
X01 Name From A Loop Item Kept After A Skip Guard On A Run Time Flag
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            CONTINUE
        END
        Run Keyword    ${name}
    END

X01a Name From A Loop Item Kept After A Skip Guard Written With A Plain Reference
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    ${flag} == ${False}
            CONTINUE
        END
        Run Keyword    ${name}
    END

X01b Name From A Loop Item Kept After A Guard On A Run Time Flag With A Log Body
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Stub Flag
        IF    not $flag
            Log    skipped
        END
        Run Keyword    ${name}
    END

X01c Name From A Loop Item Kept After A Skip Guard On A Known Flag
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${flag}    Set Variable    ${True}
        IF    not $flag
            CONTINUE
        END
        Run Keyword    ${name}
    END

X02 Name From A Loop Item With Run Time Key And Value Written Into The Expanded Dictionary
    ${one}    Create Dictionary    keyword=Step Arg
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${key}    Stub Text
        ${value}    Stub Text
        ${args}    Create Dictionary
        Set To Dictionary    ${args}    ${key}    ${value}
        Run Keyword    ${name}    &{args}
    END

X02a Name From A Loop Item With A Literal Key And A Run Time Value In The Expanded Dictionary
    ${one}    Create Dictionary    keyword=Step Arg
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${value}    Stub Text
        ${args}    Create Dictionary
        Set To Dictionary    ${args}    value    ${value}
        Run Keyword    ${name}    &{args}
    END

X02b Name From A Loop Item With A Run Time Key And A Literal Value In The Expanded Dictionary
    ${one}    Create Dictionary    keyword=Step Arg
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${key}    Stub Text
        ${args}    Create Dictionary
        Set To Dictionary    ${args}    ${key}    1
        Run Keyword    ${name}    &{args}
    END

X02c Name From A Loop Item With Run Time Key And Value Written Into A Dictionary That Is Not Expanded
    ${one}    Create Dictionary    keyword=Step Arg
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${key}    Stub Text
        ${value}    Stub Text
        ${other}    Create Dictionary
        Set To Dictionary    ${other}    ${key}    ${value}
        Run Keyword    ${name}
    END

X03 Name From A Loop Item Kept After A Branch On An Expression Over A Run Time Value
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${table}    Create Dictionary    first=${steps}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${raw}    Stub Text
        ${is_text}    Evaluate    isinstance($raw, str)
        IF    ${is_text}
            ${out}    Read Path    ${table}    first
        ELSE
            ${out}    Set Variable    ${raw}
        END
        Run Keyword    ${name}
    END

X03a Name From A Loop Item Kept After The Same Branch With Library Keywords Only
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${table}    Create Dictionary    first=${steps}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${raw}    Stub Text
        ${is_text}    Evaluate    isinstance($raw, str)
        IF    ${is_text}
            ${out}    Get From Dictionary    ${table}    first
        ELSE
            ${out}    Set Variable    ${raw}
        END
        Run Keyword    ${name}
    END

X03b Name From A Loop Item Kept After An Expression Over A Run Time Value Without A Branch
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${raw}    Stub Text
        ${is_text}    Evaluate    isinstance($raw, str)
        Run Keyword    ${name}
    END

X03c Name From A Loop Item Kept After A Decided Branch That Calls A Path Reader
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${table}    Create Dictionary    first=${steps}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${is_text}    Set Variable    ${True}
        IF    ${is_text}
            ${out}    Read Path    ${table}    first
        ELSE
            ${out}    Set Variable    ${None}
        END
        Run Keyword    ${name}
    END

X04 Name From A Loop Item Kept After A Keyword From Another File Called With A Run Time Argument
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${table}    Create Dictionary    first=${steps}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${path}    Stub Text
        ${out}    Read Path    ${table}    ${path}
        Run Keyword    ${name}
    END

X04a Name From A Loop Item Kept After A Keyword From Another File Called With A Literal Argument
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${table}    Create Dictionary    first=${steps}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${out}    Read Path    ${table}    first
        Run Keyword    ${name}
    END

X04b Name From A Loop Item Assigned After A Keyword From Another File Called With A Run Time Argument
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${table}    Create Dictionary    first=${steps}
    FOR    ${step}    IN    @{steps}
        ${path}    Stub Text
        ${out}    Read Path    ${table}    ${path}
        ${name}    Set Variable    ${step}[keyword]
        Run Keyword    ${name}
    END

X04c Name From A Loop Item Kept After A Library Keyword Called With A Run Time Argument
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${table}    Create Dictionary    first=${steps}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${path}    Stub Text
        ${out}    Get From Dictionary    ${table}    ${path}
        Run Keyword    ${name}
    END

X05 Name From A Loop Item Kept When A Run Time Dictionary Is Expanded In The Call
    ${one}    Create Dictionary    keyword=Step Arg
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${args}    Stub Dict
        Run Keyword    ${name}    &{args}
    END

X05a Name From A Loop Item Kept When A Run Time List Is Expanded In The Call
    ${one}    Create Dictionary    keyword=Step Arg
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${args}    Stub List
        Run Keyword    ${name}    @{args}
    END

X05b Name From A Loop Item Kept When A Run Time Value Is Passed By Position
    ${one}    Create Dictionary    keyword=Step Arg
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${value}    Stub Text
        Run Keyword    ${name}    ${value}
    END

X05c Name From A Loop Item Kept When A Known Dictionary Is Expanded In The Call
    ${one}    Create Dictionary    keyword=Step Arg
    ${steps}    Create List    ${one}
    FOR    ${step}    IN    @{steps}
        ${name}    Set Variable    ${step}[keyword]
        ${args}    Create Dictionary    value=1
        Run Keyword    ${name}    &{args}
    END

*** Keywords ***
Step Red
    No Operation

Step Arg
    [Arguments]    ${value}=0
    No Operation
