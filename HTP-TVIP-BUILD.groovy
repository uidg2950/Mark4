#!/usr/bin/env groovy
/*
The following variables are currently unavailable inside a Pipeline script:
NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/

// Nodes where to build
def build_node_map =
[
    'rh850_f1k':   'tvip_build',
    'rh850':       'tvip_build',
    'microsar':    'tvip_microsar_base_build'
]
String metrics_node = util.metrics_node
def build_node = build_node_map[params.BUILD_CONFIG]
def build_execution = ''

// Git - telematics-cm
def cm_branch = 'jenkins_working'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Git - conti-tvip-microsar - conti-tvip-vuc
def tvip_branch = params.CAS_BRANCH ? params.CAS_BRANCH : 'master'
def remote_tvip =  params.BUILD_CONFIG == 'microsar' ? 'microsar' : 'vuc'
remote_tvip = "buic-scm:p1/package/conti/conti-tvip-${remote_tvip}"

// Git - Forked projects
def fork = false   // If true, project is send to forks
def project_forks = [
    'vuc': [ 'buic-scm:ford_g3/conti-tvip-vuc' ]
]

// Metrics
def build_user = 'uidg4627'
def warnings_only = 'false'

/* Composed */
def abbreviated = false
def baseline_name
def baseline_name_config = ''
def workarea
def checkout_extensions = [[$class: 'CleanBeforeCheckout']]
def is_base = params.CAS_BRANCH == null || "${params.CAS_BRANCH}" == 'master' || "${params.CAS_BRANCH}" == 'gmhw'
def previous_baseline = "${params.PREVIOUS_BASELINE}" ? "${params.PREVIOUS_BASELINE}" : ' '
def previous_tools_baseline = "${params.PREVIOUS_TOOLS_BASELINE}" ? "${params.PREVIOUS_TOOLS_BASELINE}" : ' '


// Auxiliar environment variables
def testing_master_jobname='HTP-TEST-WRAPPER'

/* Do not trigger automatic build when change merged for new TVIP-VUC Baseline */
boolean event = "${params.GERRIT_EVENT_TYPE}" == 'change-merged'
boolean subject = "${params.GERRIT_CHANGE_SUBJECT}" =~ /\W*((?i)integrate tvip-vuc(?-i))\W*/

if (event && subject) {
   print "${params.GERRIT_CHANGE_SUBJECT}: change merged to build new baseline"
   currentBuild.result = 'SUCCESS'
   return
}

if (!is_base) {
    /* is_base branches will be merged agains mainline */
    def fast_forward_mode = 'FF' // FF, FF_ONLY, NO_FF
    def merge_remote = 'origin'
    def merge_strategy = 'DEFAULT'  // default, resolve, recursive, octopus, ours, subtree
    def merge_target = params.MERGE_TARGET ? params.MERGE_TARGET : 'master'
    pre_build_merge = [$class: 'PreBuildMerge',
        options: [
            fastForwardMode: fast_forward_mode,
            mergeRemote: merge_remote,
            mergeStrategy: merge_strategy,
            mergeTarget: merge_target
        ]
    ]
    checkout_extensions.add(pre_build_merge)

    /* report full name in case the scope is not public
     * if public report the incremental build as the 'official' baseline to skip the describe tag
     */
    if(scope == 'public'){
        abbreviated=true
    }
}

/*
*    Now we set the KW projects in case they are needed
*/
String klocwork_project = ''
String klocwork_project_boot = ''
String klocwork_server = ''
if(klocwork.project_map.containsKey(params.BUILD_CONFIG))
{
    klocwork_project = klocwork.project_map["${params.BUILD_CONFIG}"]['project_vuc']
    klocwork_project_boot = klocwork.project_map["${params.BUILD_CONFIG}"]['project_boot']
    klocwork_server = klocwork.project_map["${params.BUILD_CONFIG}"]['server']
}

/*
*   stream_map:
*       splitted by nodes, probably one day everithing will be done on the same
*       machine avoiding the uso of multi-purposes build for a single objective
*/
def default_releases = ['tvip_microsar', 'tvip_micro', 'Tvip_Vuc', 'Tvip']
def stream_map = [
    (build_node):
    [
        'Build'      : default_releases,
        'Test'       : ['Tvip'],
        'Variants'   : ['Tvip_Vuc', 'Tvip'],     // Custom Changes
        'Klocwork'   : default_releases,
        'Autogen'    : ['Tvip_Vuc', 'Tvip'],
        'Staging'    : default_releases,
        'Metrics'    : [],                       //While sharepoint is resolved
        'Untracked'  : default_releases,
        'Documentation' : ['Tvip'],
    ]
]
def build_stages = stream_map[build_node]


/* Configurations depends on build config */
def configuration_map = [
    'rh850':        ['no_rtc', 'power_amplifier'],
    'rh850_f1k':    ['max20094_f1k', 'power_amplifier_f1k', 'power_amplifier_max20094_f1k'],
    'microsar':     ['']
]
def flavors = configuration_map["${params.BUILD_CONFIG}"]
def flavors_str = flavors.join(' ')
def scope_map = [
     'rh850_f1k':  ['internal': 'Tvip_Vuc', 'public': 'Tvip'],
     'rh850':      ['internal': 'Tvip_Vuc', 'public': 'Tvip'],
     'microsar':   ['internal': 'tvip_micro', 'public': 'tvip_microsar']
]

/* save_package_to decides if it's a public or intenal build */
release_id = scope_map["${params.BUILD_CONFIG}"]["${params.SCOPE}"]
save_package_to = "Z:\\Project Documents\\Releases\\${scope}\\${release_id}"
if ((release_id == 'tvip_microsar') || (release_id == 'tvip_micro')){
    workarea = 'TVIP'
} else {
    workarea = 'Vehicle_Micro'
}


/* Set environment for all notes */
def env_list = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'JENKINS_HOME=' + env.JENKINS_HOME,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
/* From build parameters */
    'BUILD_CONFIG=' + params.BUILD_CONFIG,
    'BUILD_NOTES=' + params.BUILD_NOTES,
    'CAS_BRANCH=' + params.CAS_BRANCH,
    'SCOPE=' + params.SCOPE,
    'SEND_TO=' + params.SEND_TO,
    'TRIGGER_VARIANTS=' + params.TRIGGER_VARIANTS,
/* From gerrit trigger*/
/* From script */
    'PREVIOUS_BASELINE=' + previous_baseline,
    'PREVIOUS_TOOLS_BASELINE=' + previous_tools_baseline,
    'RELEASE_ID=' + release_id,
    'SAVE_PACKAGE_TO=' + save_package_to,
/* From project_map*/
    'KW_PROJECT_VUC=' + klocwork_project,
    'KW_PROJECT_BOOT=' + klocwork_project_boot,
    'KW_SERVER=' + klocwork_server
]
/* Check for public parameters */
if (scope == 'public' && is_base) {
    fork=true
    if(previous_baseline == ' ' && previous_tools_baseline == ' ') {
        error 'Public scope requires previous baselines as arguments'
    }
}


/* Main Execution */
node(build_node)
{
    if (pwd() =~ /@[0-9]+$/) {
      error 'Another build is already running. Only one concurrent build is allowed.'
    }
    /***********************************************/
    stage('Bootstrap')
    {
        /* WORKSPACE needs to be calculated for each node execution */
        workspace = util.get_workspace()
        checkout_to = "${workspace}\\telematics-cm"
        env_list = update_list("WORKSPACE=${workspace}", env_list)
        env_list = update_list("BUILD_FILES_URL=${workspace}", env_list)
        git_cleanup_script = "${workspace}\\telematics-cm\\cmlib\\util\\git_cleanup.py"

        bat("IF EXIST ${git_cleanup_script} python3 ${git_cleanup_script} \"${workspace}\"")

        try {
            // Download tvip-vuc
            checkout poll: false, scm: [$class: 'GitSCM', branches: [[name: "${tvip_branch}"]], doGenerateSubmoduleConfigurations: false, extensions: checkout_extensions, submoduleCfg: [], userRemoteConfigs: [[credentialsId: "${credentials}", url: "${remote_tvip}"]]]

            // Download telematics-cm
            checkout poll: false, scm: [$class: 'GitSCM', branches: [[name: "${cm_branch}"]], doGenerateSubmoduleConfigurations: false, extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/telematics-cm"]], submoduleCfg: [], userRemoteConfigs: [[credentialsId: "${credentials}", url: "${remote}"]]]

            // Update tools
            if("${params.BUILD_CONFIG}" != 'microsar')
            {
                bat("${workspace}\\submodules.bat")
                baseline_name_config = "_${params.BUILD_CONFIG}"
            }
            /* Baseline name is calculated at fetch time */
            baseline_name = get_baseline_name(abbreviated)
            baseline_name = "${baseline_name}${baseline_name_config}"
            previous_baseline = previous_baseline != ' ' ? previous_baseline : get_previous_baseline_name()
        } catch(err) {
            echo err.toString()
            env_list.add('BUILD_STATUS=failed')
            currentBuild.result = 'FAILURE'
        } finally {
            /*
                Append the flavor
                non base flavours called inside a CC job take the baseline from the parameter rather than calculate it
            */
            if(!is_base) {
                print 'INFO: overwriting baseline_name'
                def baseline_name_old = baseline_name
                baseline_name = "${baseline_name}_${params.CAS_BRANCH}"
                echo "'${baseline_name_old}' --> '${baseline_name}'"
            }

            if ((release_id == 'tvip_microsar') || (release_id == 'tvip_micro')){
                previous_tools_baseline = ' '
            }
            stage_location = "\\\\dpfs01p1\\didt6639\\TELEMATICS_PLATFORM\\Jenkins\\Documents\\${release_id}\\${baseline_name}"

            env_list = update_list("BASELINE_NAME=${baseline_name}", env_list)
            env_list = update_list("PREVIOUS_BASELINE=${previous_baseline}", env_list)
            env_list = update_list("PREVIOUS_TOOLS_BASELINE=${previous_tools_baseline}", env_list)
        }
    }
    /***********************************************/

    try
    {
        /***********************************************/
        stage_name = 'Build'
        /***********************************************/
        if(currentBuild.result != 'FAILURE' && build_stages[stage_name].contains(release_id))
        {
            stage("${stage_name}")
            {
                withEnv(env_list)
                {
                    // Generate changes diff and update CS
                    bat("tickets.bat ${env.PREVIOUS_BASELINE} ${env.PREVIOUS_TOOLS_BASELINE}")
                    bat("IF NOT EXIST ${stage_location} MKDIR ${stage_location}")
                    // Delete previous error exections
                    bat("IF EXIST ${stage_location}\\${workarea} RD /S/Q ${stage_location}\\${workarea}")
                    bat("IF EXIST ${workspace}\\change-log.txt COPY ${workspace}\\change-log.txt ${stage_location}\\change-log.txt")
                    bat("IF EXIST ${workspace}\\change-summary.txt COPY ${workspace}\\change-summary.txt ${stage_location}\\change-summary.txt")
                    bat("python3 ${workspace}\\telematics-cm\\git_merge_tracker_generator.py ${stage_location}\\change-log.txt ${env.BASELINE_NAME} ${env.RELEASE_ID} ${env.PREVIOUS_BASELINE}")
                    try {
                        /* Special case for aivc ipc */
                        if (tvip_branch ==  'aivc_ipc') {
                            echo 'AIVC IPC configuration, running VuC_config'
                            bat("C:\\Python27\\python.exe ${workspace}\\Vehicle_Tools\\Autogen\\VuC_config.py -c ${workspace}\\Vehicle_Micro\\Middleware\\IPC\\User_Config\\ipcConfigAIVC.json -r inc_config")
                        }
                        if (("${env.RELEASE_ID}" == 'tvip_microsar') || ("${env.RELEASE_ID}" == 'tvip_micro'))
                        {
                            build_execution = "python3 ${checkout_to}\\build_tvip_microsar.py ${env.WORKSPACE} ${env.RELEASE_ID} ${env.JOB_BASE_NAME} ${env.BASELINE_NAME} \"${env.SAVE_PACKAGE_TO}\""
                        }
                        else
                        {
                            build_execution = "python3 ${checkout_to}\\git_build_tvip.py ${env.WORKSPACE} ${env.RELEASE_ID} ${env.JOB_BASE_NAME} ${env.BASELINE_NAME} ${env.BUILD_CONFIG} \"${env.SAVE_PACKAGE_TO}\""
                        }
                        bat(build_execution)
                        }
                    catch(Exception err) {
                        // Copy ERR files in case of failure
                        echo err.toString()
                        bat("ROBOCOPY ${workspace} ${stage_location} *.err /NP /NDL /S /MIN:1")
                        error 'Failed while building platform'
                        env_list.add('BUILD_STATUS=failed')
                        currentBuild.result = 'FAILURE'
                    }
                    finally {
                        bat("IF EXIST ${workspace}\\execute.log COPY ${workspace}\\execute.log ${stage_location}\\${env.BASELINE_NAME}_build.log")
                        bat("IF EXIST ${workspace}\\Metrics.log COPY ${workspace}\\Metrics.log ${stage_location}\\Metrics.log")
                    }
                } // withEnv
            } /* stage */
        } /* check stage */

        /***********************************************/
        stage_name = 'Test'
        /***********************************************/
        if (currentBuild.result != 'FAILURE' && build_stages[stage_name].contains(release_id))
        {
            stage("${stage_name}")
            {
                withEnv(env_list)
                {
                    if ((is_base && "${env.BUILD_CONFIG}" == 'rh850') || ( "${env.CAS_BRANCH}" == 'power_amplifier_max20094_f1k' && "${env.BUILD_CONFIG}" == 'rh850_f1k'))
                    {
                        /* Start test jobs */
                        /* Note how BUILD_CONFIG is passed as RELEASE_ID. Testing jobs and beyond assume this */
                        bat("python3 ${workspace}\\telematics-cm\\jenkins_trigger_job.py ${testing_master_jobname} RELEASE_ID=${env.RELEASE_ID} BASELINE_NAME=${env.BASELINE_NAME} BUILD_CONFIG=${env.BUILD_CONFIG} BUILD_FILES_URL=${env.BUILD_FILES_URL}")
                    } /* withEnv */
                }
            } /* stage */
        } /* check stage */

        /***********************************************/
        stage_name = 'Metrics'
        /***********************************************/
        if(build_stages[stage_name].contains(release_id))
        {
            stage("${stage_name}")
            {
                withEnv(env_list)
                {
                    // Check-in into SharePoint
                    bat("powershell ${workspace}\\telematics-cm\\windows\\tvip\\UploadArtifacts.ps1 ${env.RELEASE_ID} ${env.BASELINE_NAME}")
                } /* withEnv */
            } /* stage */
        } /* check stage */

        /* Special build flavors don't run KW */
        if(is_base)
        {
            /***********************************************/
            stage_name = 'Variants'
            /***********************************************/
            if(build_stages[stage_name].contains(release_id))
            {
                stage("${stage_name}")
                {
                    withEnv(env_list)
                    {
                        if(params.TRIGGER_VARIANTS){
                            bat("${workspace}\\telematics-cm\\windows\\tvip\\promote_configurations.bat ${flavors_str}")
                            for (flavor in flavors)
                            {
                                bat("python3 ${workspace}\\telematics-cm\\jenkins_trigger_tvip.py ${env.BASELINE_NAME} ${env.SCOPE} ${env.BUILD_CONFIG} ${flavor} ${env.SEND_TO}")
                            } /* for */
                        } else {
                            echo('Skip VARIANTS build')
                        } /* TRIGGER_VARIANTS */
                    } /* withEnv */
                } /* stage */
            } /* check stage */

            /***********************************************/
            stage_name = 'Klocwork'
            /***********************************************/
            if(currentBuild.result != 'FAILURE' && build_stages[stage_name].contains(release_id))
            {
                stage("${stage_name}")
                {
                    withEnv(env_list)
                    {
                        try {
                            bat("python3 ${workspace}\\telematics-cm\\windows\\tvip\\run_tvip_klocwork.py ${workspace} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.JOB_BASE_NAME} ${env.KW_SERVER} ${env.KW_PROJECT_VUC} 0")
                            bat("python3 ${workspace}\\telematics-cm\\klocwork_report_issues.py ${env.KW_SERVER} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.KW_PROJECT_VUC} ${env.JOB_BASE_NAME}")
                            if("${params.BUILD_CONFIG}" != 'microsar')
                            {
                                bat("${workspace}\\telematics-cm\\windows\\tvip\\run_tvip_klocworks_bootloader.bat ${workspace} ${env.BASELINE_NAME} ${env.KW_PROJECT_BOOT} ${env.KW_SERVER}")
                            }
                        } catch(Exception e) {
                            echo e.toString()
                            currentBuild.result = 'FAILURE'
                            env_list.add('BUILD_STATUS=failed')
                            env_list.add('KW_BUILD=1')
                        }
                    } /* withEnv */
                } /* stage */
            } /* check stage */

            /***********************************************/
            stage_name = 'Documentation'
            /***********************************************/
            if(build_stages[stage_name].contains(release_id))
            {
                stage("${stage_name}")
                {
                    withEnv(env_list)
                    {
                        bat("CD ${workspace}\\Vehicle_tools\\Doxygen & call CREATE_OTP_ICD.bat")
                        bat("${workspace}\\telematics-cm\\windows\\tvip\\create_icd_package.bat ${workspace} ${env.RELEASE_ID} ${env.BASELINE_NAME} \"${env.SAVE_PACKAGE_TO}\"")
                        /* commenting this until Sharepoint access is fixed
                        bat("powershell ${workspace}\\telematics-cm\\windows\\CheckIn-File.ps1 ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.BASELINE_NAME}_ICD.7z") */
                    } /* withEnv */
                } /* stage */
            } /* check stage */

            /***********************************************/
            stage_name = 'Autogen'
            /***********************************************/
            if(build_stages[stage_name].contains(release_id))
            {
                stage("${stage_name}")
                {
                    withEnv(env_list)
                    {
                        bat("C:\\Python27\\python.exe ${workspace}\\Vehicle_Tools\\Autogen\\VuC_config.py -d")
                    } /* withEnv */
                } /* stage */
            } /* check stage */
        }/* !is_base */

        /***********************************************/
        stage_name = 'Untracked'
        /***********************************************/
        if(build_stages[stage_name].contains(release_id))
        {
            stage("${stage_name}")
            {
                withEnv(env_list)
                {
                    bat('git ls-files --others --exclude-standard > untracked_files')
                    bat("for %%a in (\"untracked_files\") do if %%~za GTR 0 (ECHO WARNING: UNTRACKED FILES PRESENT & TYPE untracked_files & EXIT 0)")
                } /* withEnv */
            } /* stage */
        } /* check stage */

    } catch (err) {
        echo err.toString()
        currentBuild.result = 'FAILURE'
        env_list = update_list("BUILD_NOTES=Failed_on_${stage_name}", env_list)
    } finally {
        currentBuild.description = "${baseline_name}"
        parsing_rule = "${workspace}\\telematics-cm\\config\\parsing\\bolero"
        step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule, unstableOnWarning: true, useProjectRule: true])
    } /* finally */
}  /* node */

node(metrics_node)
{
    /* WORKSPACE needs to be calculated for each node execution */
    workspace = util.get_workspace()
    env_list = update_list("WORKSPACE=${workspace}", env_list)

    // Download telematics-cm
    checkout poll: false, scm: [$class: 'GitSCM', branches: [[name: "${cm_branch}"]], doGenerateSubmoduleConfigurations: false, extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/telematics-cm"]], submoduleCfg: [], userRemoteConfigs: [[credentialsId: "${credentials}", url: "${remote}"]]]

    // Update acoording to last steps
    build_status = (currentBuild.result == 'FAILURE') ? 'failed' : 'success'
    env_list.add('BUILD_STATUS=' + build_status)

    /***********************************************/
    stage_name = 'TICKETS'
    /***********************************************/
    stage("${stage_name}")
    {
        stage_location = "/u01/app/jenkins/documents/${release_id}/${baseline_name}"
        withEnv(env_list)
        {

            // Copy the log_content generated by the console parser
            node('tp_buic-jenkins-dpk-1'){
                def baseline_doc_dir="/u01/app/jenkins/documents/${env.RELEASE_ID}/${env.BASELINE_NAME}"
                def jenkins_log_path="/opt/jenkins/homes/buic-jenkins-dpk-1/jobs/Telematics/jobs/TVIP/jobs/${env.JOB_BASE_NAME}/builds/${env.BUILD_NUMBER}"
                try {
                    sh("rsync -av ${jenkins_log_path}/log_content.html ${build_user}@${metrics_node}:${baseline_doc_dir}")
                }
                catch(Exception err) {
                    echo err.toString()
                    echo 'WARNING: retrieval of log_content failed, check the host authentication string'
                }
            } /* node */

            def packages="${baseline_name}_build.log Metrics.log log_content"
            def log_directories="${stage_location}"
            sh("python3 ${workspace}/telematics-cm/warnings_finder.py ${log_directories} ${stage_location} ${warnings_only} \"${packages}\"")
            if(("${scope}" == 'public' && is_base) && ("${params.BUILD_CONFIG}" == 'rh850' || "${params.BUILD_CONFIG}" == 'microsar'))
            {
                sh("python3 ${workspace}/telematics-cm/jira_update_integrated.py ${env.RELEASE_ID} ${env.BASELINE_NAME}")
            } /* if public && (microsar or rh850) */
        } /* withEnv */
    } /* stage */

    /***********************************************/
    stage_name = 'DELIVER'
    /***********************************************/
    stage("${stage_name}")
    {
        if (fork) {
            def local_vuc_dir = "${remote_tvip}"
            // Download tvip
            checkout poll: false, scm: [$class: 'GitSCM', branches: [[name: "${tvip_branch}"]], doGenerateSubmoduleConfigurations: false, extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/${local_vuc_dir}"]], submoduleCfg: [], userRemoteConfigs: [[credentialsId: "${credentials}", url: "${remote_tvip}"]]]
            dir("${local_vuc_dir}"){
                for (remote_fork in project_forks[params.BUILD_CONFIG])
                {
                    if("${tvip_branch}" == 'master'){
                        sh("git push --no-thin ${remote_fork} HEAD:refs/heads/${tvip_branch}")
                        sh("git push ${remote_fork} --tags")
                    } else {
                        echo 'Sync fork master only'
                    }
                }
            }
        } else {
            echo 'Project not synched'
        }
    } /* stage */

    /***********************************************/
    stage('Notify')
    /***********************************************/
    {
        withEnv(env_list)
        {
            sh("""python3 ${workspace}/telematics-cm/build_email_generator.py ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.BUILD_LOG_URL} ${env.workspace} '${env.BUILD_NOTES}' '${env.SEND_TO}' ${env.BUILD_STATUS}""")
        }
    } /* stage */
} /* node */
/* End Main Execution */


/*
 * Method definition
 */
def update_list(String element, List env_list)
{
    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    def found = false
    def element_key = element.tokenize('=').getAt(0)
    def element_value = element.tokenize('=').getAt(1)

    for (env in env_list)
    {
        def env_key = env.tokenize('=').getAt(0)
        def env_value = env.tokenize('=').getAt(1)

        if (!found && element_key == env_key )
        {
            found = true
            if(element_value != env_value)
            {
                print "INFO: overwriting list element ${env_key}"
                echo "'${env_value}' --> '${element_value}'"
                env_value = element_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        }
        env_list_clone.add("${env_key}=${env_value}")
    } /* for */

    if (!found ){
        echo "Add new element ${element}"
        env_list_clone.add(element)
    } /* if not updated  */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_list */

def get_baseline_name(Boolean abbreviated=false)
{
    def baseline_name_file = 'baseline_name'
    def describe_command = 'git describe --tags'
    if (abbreviated) {
        describe_command += ' --abbrev=0'
    }
    baseline_name_command = "${describe_command} > ${baseline_name_file}"

    if(isUnix()){ sh "${baseline_name_command}" } else { bat "${baseline_name_command}" }
    baseline_name = readFile("${baseline_name_file}")
    baseline_name = baseline_name.trim() // Remove endline which causes joins to fail
    return baseline_name
} // get_baseline_name

def get_previous_baseline_name()
{
    previous_baseline_file = 'previous_baseline'
    previous_baseline_command = "git describe --tags --abbrev=0 > ${previous_baseline_file}"

    if(isUnix()){ sh "${previous_baseline_command}" } else { bat "${previous_baseline_command}" }
    previous_baseline_name = readFile("${previous_baseline_file}")
    previous_baseline_name = previous_baseline_name.trim() // Remove endline which causes joins to fail
    return previous_baseline_name
} /* get_previous_baseline_name */
