*** Settings ***
Library    String
Library    Collections
Variables    variables.py
Variables    data.json
Resource    helper.resource

*** Variables ***
@{TARGETS}    Target One    Target Two
@{LABELS}    a    b

*** Test Cases ***
Python string upper
    ${x}    Evaluate    'target one'.title()
    Run Keyword    ${x}

Python string replace
    ${x}    Evaluate    'Target Two'.replace('Two', 'One')
    Run Keyword    ${x}

Python join
    ${x}    Evaluate    ' '.join(['Target', 'One'])
    Run Keyword    ${x}

Python f string
    ${x}    Evaluate    f'{"Target"} {"One"}'
    Run Keyword    ${x}

Python tuple index
    ${x}    Evaluate    ('Target One', 'Target Two')[0]
    Run Keyword    ${x}

Python dict get
    ${x}    Evaluate    {'key': 'Target One'}.get('key')
    Run Keyword    ${x}

Python sorted
    ${x}    Evaluate    sorted(['Target Two', 'Target One'])[0]
    Run Keyword    ${x}

Python format
    ${x}    Evaluate    '{} {}'.format('Target', 'One')
    Run Keyword    ${x}

Python list comprehension
    ${x}    Evaluate    [x.upper() for x in ['target one']][0].title()
    Run Keyword    ${x}

Python module
    ${x}    Evaluate    json.loads('[\"Target One\"]')[0]    modules=json
    Run Keyword    ${x}

String library uppercase
    ${x}    Convert To Upper Case    target one
    Run Keyword    ${x}

String library split
    @{parts}    Split String    Target One    ${SPACE}
    ${x}    Catenate    SEPARATOR=${SPACE}    @{parts}
    Run Keyword    ${x}

Variable expression inline
    Run Keyword    ${{'Target ' + 'One'}}

Variable list slice
    @{items}    Create List    Target One    Target Two
    Run Keyword    ${items}[0:1][0]

Loop range expression
    FOR    ${i}    IN RANGE    1 + 1
        Run Keyword    ${TARGETS}[${i}]
    END

Nested evaluate call
    Run Keyword    ${{'Target {}'.format('One')}}

*** Keywords ***
Target One
    No Operation
Target Two
    No Operation
Add ${number:\d+} Items
    No Operation
A greeting for ${name}
    No Operation
